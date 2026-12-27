package de.ibikus.appa.hephaestus.modernjava.patterns.actor;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Owns the stock. The map is an ordinary one and never leaves this class: whoever wants to know or change something
 * sends a message, and the answer is a message too.
 */
public final class StockKeeper implements AutoCloseable {

    public sealed interface Message {}

    public record Deliver(String product, int pieces) implements Message {}

    public record Take(String product, Consumer<Taken> replyTo) implements Message {}

    public record Count(String product, Consumer<Integer> replyTo) implements Message {}

    public record Taken(String product, boolean given) {}

    private final Map<String, Integer> pieces = new HashMap<>();
    private final Actor<Message> actor = new Actor<>(this::receive);

    public boolean tell(Message message) {
        return actor.tell(message);
    }

    private void receive(Message message) {
        switch (message) {
            case Deliver(var product, var count) -> pieces.merge(product, count, Integer::sum);
            case Take(var product, var replyTo) -> {
                int left = pieces.getOrDefault(product, 0);
                if (left > 0) {
                    pieces.put(product, left - 1);
                }
                replyTo.accept(new Taken(product, left > 0));
            }
            case Count(var product, var replyTo) -> replyTo.accept(pieces.getOrDefault(product, 0));
        }
    }

    @Override
    public void close() {
        actor.close();
    }
}
