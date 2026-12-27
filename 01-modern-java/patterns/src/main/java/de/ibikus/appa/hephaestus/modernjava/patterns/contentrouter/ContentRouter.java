package de.ibikus.appa.hephaestus.modernjava.patterns.contentrouter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Sends every message to exactly one channel, chosen by what is in it. The sender knows the router only; the rules
 * stand in one place and are asked in order. Immutable: {@code when} returns a router with one more rule.
 */
public final class ContentRouter<M> implements Consumer<M> {

    private record Route<M>(Predicate<? super M> matches, Consumer<? super M> channel) {}

    private final List<Route<M>> routes;
    private final Consumer<? super M> otherwise;

    private ContentRouter(List<Route<M>> routes, Consumer<? super M> otherwise) {
        this.routes = List.copyOf(routes);
        this.otherwise = otherwise;
    }

    /** The channel for messages that no rule knows comes first, so that nobody forgets it. */
    public static <M> ContentRouter<M> otherwise(Consumer<? super M> channel) {
        return new ContentRouter<>(List.of(), channel);
    }

    public ContentRouter<M> when(Predicate<? super M> matches, Consumer<? super M> channel) {
        var more = new ArrayList<>(routes);
        more.add(new Route<>(matches, channel));
        return new ContentRouter<>(more, otherwise);
    }

    @Override
    public void accept(M message) {
        for (var route : routes) {
            if (route.matches().test(message)) {
                route.channel().accept(message);
                return;
            }
        }
        otherwise.accept(message);
    }
}
