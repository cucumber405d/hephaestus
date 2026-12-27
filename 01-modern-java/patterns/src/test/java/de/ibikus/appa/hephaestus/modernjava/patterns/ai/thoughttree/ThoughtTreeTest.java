package de.ibikus.appa.hephaestus.modernjava.patterns.ai.thoughttree;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.Model;
import de.ibikus.appa.hephaestus.modernjava.patterns.ai.ScriptedModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The task: a blade that is hard and does not break. Hardening at once looks best and leads nowhere. */
class ThoughtTreeTest {

    private static final Map<String, String> NEXT_STEPS = Map.of(
            "", "harden\n\n  forge \npolish",
            "harden", "grind",
            "forge", "harden\ngrind",
            "polish", "sell");
    private static final Map<String, String> RATINGS = Map.of(
            "harden", "7",
            "forge", "6",
            "polish", "1",
            "harden > grind", "3",
            "forge > harden", "9",
            "forge > grind", "2");

    private final List<String> thoughtAbout = new ArrayList<>();
    private final List<String> rated = new ArrayList<>();
    private final Model thinker = prompt -> {
        thoughtAbout.add(line(prompt, "So far: "));
        return NEXT_STEPS.getOrDefault(thoughtAbout.getLast(), "");
    };
    private final Model judge = prompt -> {
        rated.add(line(prompt, "Path: "));
        return RATINGS.get(rated.getLast());
    };

    private static String line(String prompt, String label) {
        return prompt.lines()
                .filter(line -> line.startsWith(label))
                .findFirst()
                .orElseThrow()
                .substring(label.length());
    }

    @Test
    void theSecondBestBeginningMayLeadToTheBestEnd() {
        assertThat(new ThoughtTree(thinker, judge, 2, 2).solve("a blade")).containsExactly("forge", "harden");
    }

    @Test
    void withOneBranchTheTreeIsGreedyAndMissesIt() {
        assertThat(new ThoughtTree(thinker, judge, 1, 2).solve("a blade")).containsExactly("harden", "grind");
    }

    @Test
    void aBranchThatWasCutIsNotThoughtFurther() {
        new ThoughtTree(thinker, judge, 2, 2).solve("a blade");

        assertThat(thoughtAbout).containsExactly("", "harden", "forge");
        assertThat(rated).hasSize(6); // two levels, nine calls for one answer
    }

    @Test
    void whenNobodyKnowsHowToGoOnTheBestPathSoFarIsTheAnswer() {
        assertThat(new ThoughtTree(thinker, judge, 2, 5).solve("a blade")).containsExactly("forge", "harden");
    }

    @Test
    void aJudgeThatTalksHasNotRecommendedThePath() {
        var chatty = ScriptedModel.saying("Great idea, 10 of 10!", " 1 ");

        assertThat(new ThoughtTree(ScriptedModel.saying("harden\nforge"), chatty, 1, 1).solve("a blade"))
                .containsExactly("forge");
    }

    @Test
    void aTaskWithoutIdeasHasAnEmptyAnswer() {
        assertThat(new ThoughtTree(ScriptedModel.saying(""), judge, 2, 3).solve("a spaceship"))
                .isEmpty();
    }
}
