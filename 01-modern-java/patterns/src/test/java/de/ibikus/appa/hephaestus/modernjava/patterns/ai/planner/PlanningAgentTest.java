package de.ibikus.appa.hephaestus.modernjava.patterns.ai.planner;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.ScriptedModel;
import de.ibikus.appa.hephaestus.modernjava.patterns.ai.planner.PlanningAgent.Done;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class PlanningAgentTest {

    private final List<String> work = new ArrayList<>();
    private final Map<String, UnaryOperator<String>> workers = Map.of(
            "stock", task -> doing("stock", task, "2 bars"),
            "smith", task -> doing("smith", task, "forged"),
            "courier",
                    task -> {
                        throw new IllegalStateException("no van today");
                    });

    private String doing(String worker, String task, String result) {
        work.add(worker + " " + task);
        return result;
    }

    @Test
    void thePlanIsMadeOnceAndCarriedOutInItsOrder() {
        var planner = ScriptedModel.saying("stock: C60\n\nsmith : knife: long");

        var report = new PlanningAgent(planner, workers, 3).pursue("a knife");

        assertThat(report.finished()).isTrue();
        assertThat(report.done())
                .containsExactly(new Done("stock", "C60", "2 bars"), new Done("smith", "knife: long", "forged"));
        assertThat(planner.prompts()).hasSize(1);
        assertThat(planner.prompts().getFirst()).contains("Goal: a knife", "[courier, smith, stock]");
    }

    @Test
    void aPlanWithAnUnknownWorkerIsSentBackBeforeAnythingHappens() {
        var planner = ScriptedModel.saying("stock: C60\nwizard: enchant", "smith: knife");

        var report = new PlanningAgent(planner, workers, 3).pursue("a knife");

        assertThat(report.finished()).isTrue();
        assertThat(work).containsExactly("smith knife");
        assertThat(planner.prompts().getLast()).contains("nobody here is called 'wizard'", "Done: []");
    }

    @Test
    void afterAFailureTheNewPlanKnowsWhatIsDone() {
        var planner = ScriptedModel.saying("smith: knife\ncourier: deliver\nstock: count", "stock: keep the knife");

        var report = new PlanningAgent(planner, workers, 3).pursue("a knife at the door");

        assertThat(report.finished()).isTrue();
        assertThat(work).containsExactly("smith knife", "stock keep the knife");
        assertThat(planner.prompts().getLast()).contains("courier failed: no van today", "result=forged");
    }

    @Test
    void thePlannerHasNotEndlessTries() {
        var planner = ScriptedModel.saying("", "courier: deliver");

        var report = new PlanningAgent(planner, workers, 2).pursue("a delivery");

        assertThat(report.finished()).isFalse();
        assertThat(report.done()).isEmpty();
        assertThat(planner.prompts()).hasSize(2);
        assertThat(planner.prompts().getLast()).contains("the plan has no steps");
    }

    @Test
    void aStepWithoutATaskIsStillAStep() {
        assertThat(new PlanningAgent(ScriptedModel.saying("smith"), workers, 1)
                        .pursue("anything")
                        .done())
                .containsExactly(new Done("smith", "", "forged"));
    }
}
