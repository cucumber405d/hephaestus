package de.ibikus.appa.hephaestus.modernjava.patterns.ai.planner;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.Model;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * Planner and executor: one model writes the whole plan, others carry out its steps. A plan can be checked before
 * anything happens, and that is its advantage over deciding step by step. If a step fails, the planner writes a new
 * plan and is told what is done already.
 */
public final class PlanningAgent {

    public record Done(String worker, String task, String result) {}

    public record Report(boolean finished, List<Done> done) {}

    private record Step(String worker, String task) {}

    private final Model planner;
    private final Map<String, UnaryOperator<String>> workers;
    private final int maxPlans;

    /** @param workers who can do something, by name; a worker may be a model, a tool or a plain method */
    public PlanningAgent(Model planner, Map<String, UnaryOperator<String>> workers, int maxPlans) {
        this.planner = planner;
        this.workers = Map.copyOf(workers);
        this.maxPlans = maxPlans;
    }

    // tag::pursue[]
    public Report pursue(String goal) {
        var done = new ArrayList<Done>();
        var trouble = "none";
        for (int plans = 0; plans < maxPlans; plans++) {
            var plan =
                    read(planner.answer("Goal: %s\nWorkers: %s\nDone: %s\nTrouble: %s\nPlan, one 'worker: task' a line:"
                            .formatted(goal, workers.keySet().stream().sorted().toList(), done, trouble)));
            var problem = objection(plan).or(() -> execute(plan, done));
            if (problem.isEmpty()) {
                return new Report(true, List.copyOf(done));
            }
            trouble = problem.get();
        }
        return new Report(false, List.copyOf(done));
    }
    // end::pursue[]

    /** Asked before the first step: half a plan is worse than none. */
    private Optional<String> objection(List<Step> plan) {
        if (plan.isEmpty()) {
            return Optional.of("the plan has no steps");
        }
        return plan.stream()
                .map(Step::worker)
                .filter(worker -> !workers.containsKey(worker))
                .findFirst()
                .map(worker -> "nobody here is called '" + worker + "'");
    }

    private Optional<String> execute(List<Step> plan, List<Done> done) {
        for (var step : plan) {
            try {
                done.add(new Done(
                        step.worker(), step.task(), workers.get(step.worker()).apply(step.task())));
            } catch (RuntimeException e) {
                return Optional.of(step.worker() + " failed: " + e.getMessage());
            }
        }
        return Optional.empty();
    }

    private static List<Step> read(String plan) {
        return plan.lines()
                .filter(line -> !line.isBlank())
                .map(line -> line.split(":", 2))
                .map(parts -> new Step(parts[0].strip(), parts.length == 2 ? parts[1].strip() : ""))
                .toList();
    }
}
