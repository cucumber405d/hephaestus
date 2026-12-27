package de.ibikus.appa.hephaestus.modernjava.patterns.splitter;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.IntStream;

/**
 * Aggregator: collects the answers of an order and gives one result, when the last part is there or when the patience
 * ends. Three questions make it harder than the splitter: which messages belong together, when the set is complete,
 * and what happens if it never is. The state lives in memory and one thread uses it; behind a real broker it has to
 * survive a restart.
 */
public final class AnswerAggregator {

    private record Pending(int parts, Instant deadline, SortedMap<Integer, StockAnswer> answers) {}

    private final Duration patience;
    private final Map<String, Pending> pending = new HashMap<>();

    public AnswerAggregator(Duration patience) {
        this.patience = patience;
    }

    /** Called before the parts are sent. */
    public void expect(String orderId, int parts, Instant now) {
        pending.put(orderId, new Pending(parts, now.plus(patience), new TreeMap<>()));
    }

    /** The result, if this was the last missing part. An answer nobody waits for any more is ignored. */
    public Optional<OrderAnswer> add(StockAnswer answer) {
        var order = pending.get(answer.orderId());
        if (order == null) {
            return Optional.empty();
        }
        if (answer.part() < 1 || answer.part() > order.parts()) {
            throw new IllegalArgumentException("The order has " + order.parts() + " parts: " + answer);
        }
        order.answers().putIfAbsent(answer.part(), answer);
        return order.answers().size() == order.parts()
                ? Optional.of(finish(answer.orderId(), order))
                : Optional.empty();
    }

    /** The incomplete results of the orders whose time is up. Somebody has to call it: a timer, a scheduled task. */
    public List<OrderAnswer> expire(Instant now) {
        var late = new ArrayList<OrderAnswer>();
        for (var order : List.copyOf(pending.entrySet())) {
            if (!now.isBefore(order.getValue().deadline())) {
                late.add(finish(order.getKey(), order.getValue()));
            }
        }
        return late;
    }

    private OrderAnswer finish(String orderId, Pending order) {
        pending.remove(orderId);
        var missing = IntStream.rangeClosed(1, order.parts())
                .filter(part -> !order.answers().containsKey(part))
                .boxed()
                .toList();
        return new OrderAnswer(orderId, List.copyOf(order.answers().values()), missing);
    }
}
