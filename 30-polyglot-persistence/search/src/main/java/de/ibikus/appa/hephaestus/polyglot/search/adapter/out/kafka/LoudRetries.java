package de.ibikus.appa.hephaestus.polyglot.search.adapter.out.kafka;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.listener.RetryListener;

/** Spring Kafka logs the retries of a batch at DEBUG only: with endless retries the projection would stop in silence. */
class LoudRetries implements RetryListener {

    private static final Logger LOG = LoggerFactory.getLogger(LoudRetries.class);

    @Override
    public void failedDelivery(ConsumerRecords<?, ?> records, Exception ex, int attempt) {
        LOG.error(
                "The projection stands still: attempt {} for {} record(s) failed: {}",
                attempt,
                records.count(),
                NestedExceptionUtils.getMostSpecificCause(ex).toString());
    }

    @Override
    public void failedDelivery(ConsumerRecord<?, ?> record, @Nullable Exception ex, int attempt) {
        LOG.error(
                "The projection stands still: attempt {} for {}-{}@{} failed",
                attempt,
                record.topic(),
                record.partition(),
                record.offset(),
                ex);
    }
}
