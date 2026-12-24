package de.ibikus.appa.hephaestus.polyglot.search.adapter.out.kafka;

import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ChangeFeed;
import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ChangeFeeds;
import de.ibikus.appa.hephaestus.polyglot.search.domain.FeedProgress;
import de.ibikus.appa.hephaestus.polyglot.search.domain.IndexUnavailableException;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemChange;
import jakarta.annotation.PreDestroy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.listener.BatchMessageListener;
import org.springframework.kafka.listener.ContainerProperties.AssignmentCommitOption;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.stereotype.Component;

/**
 * The catalog's topic. A reader is a consumer group of its own: a new group begins at the first record, and because the
 * topic is compacted, that is the last state of every item.
 */
@Component
class KafkaChangeFeeds implements ChangeFeeds {

    private static final Logger LOG = LoggerFactory.getLogger(KafkaChangeFeeds.class);
    private static final int ANSWER_WITHIN_S = 5;

    private final ConcurrentKafkaListenerContainerFactory<?, ?> containers;
    private final ItemChangeReader reader;
    private final Admin admin;
    private final String topic;
    private final Set<MessageListenerContainer> running = ConcurrentHashMap.newKeySet();

    KafkaChangeFeeds(
            ConcurrentKafkaListenerContainerFactory<?, ?> containers,
            ItemChangeReader reader,
            Admin admin,
            @Value("${search.topic}") String topic) {
        this.containers = containers;
        this.reader = reader;
        this.admin = admin;
        this.topic = topic;
    }

    @Override
    public ChangeFeed open(String group, Consumer<List<ItemChange>> sink) {
        var container = containers.createContainer(topic);
        container.setBeanName(group);
        var properties = container.getContainerProperties();
        properties.setGroupId(group);
        properties.setMessageListener((BatchMessageListener<String, String>)
                records -> sink.accept(records.stream().map(reader::read).toList()));
        // The end of a topic may be offsets without a record: transaction markers, tombstones cleaned away. Without
        // these two the group would never commit past them, and a rebuild would wait for its last record forever.
        properties.setFixTxOffsets(true);
        properties.setAssignmentCommitOption(AssignmentCommitOption.ALWAYS);
        container.start();
        running.add(container);
        return new Feed(group, container);
    }

    @PreDestroy
    void stopAll() {
        running.forEach(MessageListenerContainer::stop);
    }

    private class Feed implements ChangeFeed {

        private final String group;
        private final MessageListenerContainer container;

        Feed(String group, MessageListenerContainer container) {
            this.group = group;
            this.container = container;
        }

        @Override
        public Optional<FeedProgress> progress() {
            try {
                var partitions = get(admin.describeTopics(List.of(topic)).allTopicNames())
                        .get(topic)
                        .partitions();
                var latest = new HashMap<TopicPartition, OffsetSpec>();
                partitions.forEach(
                        partition -> latest.put(new TopicPartition(topic, partition.partition()), OffsetSpec.latest()));
                var ends = new HashMap<Integer, Long>();
                get(admin.listOffsets(latest).all())
                        .forEach((partition, end) -> ends.put(partition.partition(), end.offset()));
                return Optional.of(new FeedProgress(positions(), ends));
            } catch (ExecutionException e) {
                if (e.getCause() instanceof UnknownTopicOrPartitionException) {
                    return Optional.empty();
                }
                throw new IndexUnavailableException("Kafka does not tell the progress of " + group, e);
            }
        }

        private Map<Integer, Long> positions() throws ExecutionException {
            var positions = new HashMap<Integer, Long>();
            try {
                get(admin.listConsumerGroupOffsets(group).partitionsToOffsetAndMetadata())
                        .forEach((partition, committed) -> {
                            if (committed != null) {
                                positions.put(partition.partition(), committed.offset());
                            }
                        });
            } catch (ExecutionException e) {
                if (!(e.getCause() instanceof GroupIdNotFoundException)) {
                    throw e;
                }
            }
            return positions;
        }

        @Override
        public void close() {
            container.stop();
            running.remove(container);
            try {
                get(admin.deleteConsumerGroups(List.of(group)).all());
            } catch (ExecutionException | IndexUnavailableException e) {
                // Kafka forgets an unused group by itself after a week
                LOG.warn("Consumer group {} is not deleted: {}", group, e.getMessage());
            }
        }

        private <T> T get(KafkaFuture<T> answer) throws ExecutionException {
            try {
                return answer.get(ANSWER_WITHIN_S, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                throw new IndexUnavailableException("Kafka does not answer", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IndexUnavailableException("Interrupted while asking Kafka", e);
            }
        }
    }
}
