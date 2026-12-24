package de.ibikus.appa.hephaestus.modernjava.patterns.ai.crew;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.ScriptedModel;
import de.ibikus.appa.hephaestus.modernjava.patterns.ai.crew.Crew.Answer;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class CrewTest {

    private static final String DIVISION =
            "Here is my plan\nsteel: Which steel for an axe?\nprice : What does it cost?";

    @Test
    void eachSpecialistSeesOnlyItsPartAndTheForemanPutsThemTogether() throws InterruptedException {
        var foreman = ScriptedModel.saying(DIVISION, "C60, for 90 euros");
        var steel = ScriptedModel.saying("C60");
        var price = ScriptedModel.saying("90 euros");

        var answer = new Crew(foreman, Map.of("steel", steel, "price", price)).answer("An axe: of what, and how much?");

        assertThat(answer.text()).isEqualTo("C60, for 90 euros");
        assertThat(answer.missing()).isEmpty();
        assertThat(steel.prompts()).containsExactly("Which steel for an axe?");
        assertThat(price.prompts()).containsExactly("What does it cost?");
        assertThat(foreman.prompts().getFirst()).contains("[price, steel]", "An axe: of what, and how much?");
        assertThat(foreman.prompts().getLast()).contains("Found: [steel: C60, price: 90 euros]", "Missing: []");
    }

    /** Neither gets past the barrier alone: one after the other, both would fail. */
    @Test
    void theSpecialistsWorkAtTheSameTime() throws InterruptedException {
        var both = new CyclicBarrier(2);

        var answer = new Crew(
                        ScriptedModel.saying(DIVISION, "together"),
                        Map.of("steel", question -> meet(both), "price", question -> meet(both)))
                .answer("An axe?");

        assertThat(answer.missing()).isEmpty();
    }

    private static String meet(CyclicBarrier barrier) {
        try {
            barrier.await(5, TimeUnit.SECONDS);
            return "met";
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void whoFailsOrDoesNotExistIsNamedAsMissing() throws InterruptedException {
        var foreman = ScriptedModel.saying(DIVISION + "\nwizard: Is it magic?", "C60, price unknown");
        var crew = new Crew(foreman, Map.of("steel", question -> "C60", "price", question -> {
            throw new IllegalStateException("asleep");
        }));

        assertThat(crew.answer("An axe?")).isEqualTo(new Answer("C60, price unknown", List.of("price", "wizard")));
        assertThat(foreman.prompts().getLast()).contains("Found: [steel: C60]", "Missing: [price, wizard]");
    }
}
