package de.ibikus.appa.hephaestus.modernjava.patterns.ai.thoughttree;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.Model;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Tree of thoughts as a beam search: the thinker proposes next steps, the judge rates every path so far, and only the
 * best few are thought further. The price is the number of calls: one per open branch and one per proposed step.
 */
public final class ThoughtTree {

    private record Branch(List<String> steps, int rating) {}

    private final Model thinker;
    private final Model judge;
    private final int width;
    private final int depth;

    /** @param width how many branches survive a level; 1 is the greedy way, which never comes back to a second choice */
    public ThoughtTree(Model thinker, Model judge, int width, int depth) {
        this.thinker = thinker;
        this.judge = judge;
        this.width = width;
        this.depth = depth;
    }

    // tag::solve[]
    /** The best path found; it is shorter than the depth when nobody knows how to go on. */
    public List<String> solve(String task) {
        var open = List.of(new Branch(List.of(), 0));
        for (int level = 0; level < depth; level++) {
            var grown = open.stream().flatMap(branch -> grow(task, branch)).toList();
            if (grown.isEmpty()) {
                break;
            }
            open = grown.stream()
                    .sorted(Comparator.comparingInt(Branch::rating).reversed())
                    .limit(width)
                    .toList();
        }
        return open.getFirst().steps();
    }
    // end::solve[]

    private Stream<Branch> grow(String task, Branch branch) {
        var proposals =
                thinker.answer("Task: " + task + "\nSo far: " + path(branch.steps()) + "\nNext steps, one a line:");
        return proposals
                .lines()
                .map(String::strip)
                .filter(step -> !step.isEmpty())
                .map(step -> {
                    var steps = new ArrayList<>(branch.steps());
                    steps.add(step);
                    return new Branch(List.copyOf(steps), rate(task, steps));
                });
    }

    private int rate(String task, List<String> steps) {
        var rating = judge.answer("Task: " + task + "\nPath: " + path(steps) + "\nRate it from 0 to 10:");
        try {
            return Integer.parseInt(rating.strip());
        } catch (NumberFormatException e) {
            return 0; // a judge that talks instead of rating has not recommended the path
        }
    }

    private static String path(List<String> steps) {
        return String.join(" > ", steps);
    }
}
