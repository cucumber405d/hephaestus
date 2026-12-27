package de.ibikus.appa.hephaestus.modernjava.patterns.ai.agentloop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.Model;
import de.ibikus.appa.hephaestus.modernjava.patterns.ai.ScriptedModel;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class FurnaceAgentTest {

    /** Heats by 100 degrees and cools by 50. */
    private static final class SmallFurnace implements Furnace {
        private int celsius;

        SmallFurnace(int celsius) {
            this.celsius = celsius;
        }

        @Override
        public int celsius() {
            return celsius;
        }

        @Override
        public void heat() {
            celsius += 100;
        }

        @Override
        public void cool() {
            celsius -= 50;
        }
    }

    /** Stands in for a model that reads the prompt: compares the temperature with the goal. */
    private static final Model SENSIBLE = prompt -> {
        var numbers = Pattern.compile("\\d+")
                .matcher(prompt)
                .results()
                .mapToInt(match -> Integer.parseInt(match.group()))
                .toArray();
        return numbers[2] < numbers[0] ? "HEAT" : "COOL";
    };

    @Test
    void everyStepStartsFromWhatTheFurnaceShowsNow() {
        var model = ScriptedModel.saying("HEAT", "heat ", "COOL");

        var outcome = new FurnaceAgent(model, new SmallFurnace(680), 1000, 10).pursue(new Goal(810, 830));

        assertThat(outcome.reached()).isTrue();
        assertThat(outcome.celsius()).isEqualTo(830);
        assertThat(outcome.steps()).containsExactly("HEAT", "HEAT", "COOL");
        assertThat(model.prompts()).hasSize(3);
        assertThat(model.prompts().get(0)).contains("Goal: 810 to 830", "Now: 680", "Done: []");
        assertThat(model.prompts().get(2)).contains("Now: 880", "Done: [HEAT, HEAT]");
    }

    /** The same agent, nothing reprogrammed: only the goal is another one. */
    @Test
    void anotherGoalLeadsToOtherSteps() {
        assertThat(new FurnaceAgent(SENSIBLE, new SmallFurnace(700), 1000, 10)
                        .pursue(new Goal(890, 910))
                        .steps())
                .containsExactly("HEAT", "HEAT");
        assertThat(new FurnaceAgent(SENSIBLE, new SmallFurnace(700), 1000, 10)
                        .pursue(new Goal(590, 610))
                        .steps())
                .containsExactly("COOL", "COOL");
    }

    @Test
    void aGoalAlreadyReachedCostsNoCall() {
        var outcome =
                new FurnaceAgent(ScriptedModel.saying(), new SmallFurnace(820), 1000, 10).pursue(new Goal(820, 820));

        assertThat(outcome.reached()).isTrue();
        assertThat(outcome.steps()).isEmpty();
    }

    @Test
    void theModelCannotDeclareTheGoalReached() {
        var furnace = new SmallFurnace(20);

        var outcome =
                new FurnaceAgent(prompt -> "DONE, 820 degrees reached", furnace, 1000, 4).pursue(new Goal(810, 830));

        assertThat(outcome.reached()).isFalse();
        assertThat(outcome.celsius()).isEqualTo(20);
        assertThat(outcome.steps()).containsExactly("WAIT", "WAIT", "WAIT", "WAIT");
    }

    @Test
    void theLimitOfTheFurnaceIsNotTheModelsDecisionAndTheModelHearsOfIt() {
        var model = ScriptedModel.saying("HEAT", "HEAT", "COOL");
        var furnace = new SmallFurnace(900);

        var outcome = new FurnaceAgent(model, furnace, 1000, 3).pursue(new Goal(1100, 1200));

        assertThat(outcome.reached()).isFalse();
        assertThat(outcome.steps()).containsExactly("HEAT", "HEAT refused", "COOL");
        assertThat(outcome.celsius()).isEqualTo(950);
        assertThat(model.prompts().getLast()).contains("Done: [HEAT, HEAT refused]");
    }

    @Test
    void aGoalUpsideDownIsRejected() {
        assertThatThrownBy(() -> new Goal(830, 810)).isInstanceOf(IllegalArgumentException.class);
    }
}
