package de.ibikus.appa.hephaestus.modernjava.patterns.splitter;

import de.ibikus.appa.hephaestus.modernjava.java16.OrderLine;
import java.util.List;
import java.util.stream.IntStream;

/** Splitter: one message per line, numbered from 1. Several stocks can answer them side by side. */
public final class OrderSplitter {

    private OrderSplitter() {}

    public static List<StockRequest> split(String orderId, List<OrderLine> lines) {
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("Order without lines: " + orderId);
        }
        return IntStream.range(0, lines.size())
                .mapToObj(i -> new StockRequest(
                        orderId,
                        i + 1,
                        lines.get(i).materialCode(),
                        lines.get(i).quantity()))
                .toList();
    }
}
