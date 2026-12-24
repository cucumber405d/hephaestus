package de.ibikus.appa.hephaestus.modernjava.patterns.ai.graph;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * The steps of an application as a graph: a node changes the state, its edge reads the state and names the next node.
 * Unlike a chain it can branch and go back. After every node the journal gets a checkpoint, and a run that broke off
 * goes on from there instead of paying for the same model calls again.
 */
public final class Graph<S> {

    public static final String END = "end";

    public record Node<S>(String name, UnaryOperator<S> work, Function<S, String> next) {}

    /** The state after a node and where to go on. */
    public record Checkpoint<S>(String next, S state) {}

    private final Map<String, Node<S>> nodes;
    private final int maxSteps;

    public Graph(List<Node<S>> nodes, int maxSteps) {
        this.nodes = nodes.stream().collect(Collectors.toMap(Node::name, Function.identity()));
        this.maxSteps = maxSteps;
    }

    // tag::run[]
    public S run(Checkpoint<S> from, Consumer<Checkpoint<S>> journal) {
        var current = from;
        for (int step = 0; !current.next().equals(END); step++) {
            if (step == maxSteps) {
                throw new IllegalStateException("Still at '" + current.next() + "' after " + maxSteps + " steps");
            }
            var node = nodes.get(current.next());
            if (node == null) {
                throw new IllegalStateException("No node '" + current.next() + "'");
            }
            var state = node.work().apply(current.state());
            current = new Checkpoint<>(node.next().apply(state), state);
            journal.accept(current);
        }
        return current.state();
    }
    // end::run[]
}
