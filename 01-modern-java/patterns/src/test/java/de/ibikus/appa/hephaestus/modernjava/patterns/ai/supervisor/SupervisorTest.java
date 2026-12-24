package de.ibikus.appa.hephaestus.modernjava.patterns.ai.supervisor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.ScriptedModel;
import de.ibikus.appa.hephaestus.modernjava.patterns.ai.supervisor.Supervisor.Reviewed;
import org.junit.jupiter.api.Test;

class SupervisorTest {

    private static final String TASK = "Describe the anvil";

    @Test
    void anApprovedTextIsNotTouchedAgain() {
        var worker = ScriptedModel.saying("An anvil of 80 kg.");
        var critic = ScriptedModel.saying("OK\n");

        assertThat(new Supervisor(worker, critic, 3).haveWritten(TASK))
                .isEqualTo(new Reviewed("An anvil of 80 kg.", true, ""));
        assertThat(critic.prompts().getFirst()).contains(TASK, "An anvil of 80 kg.");
    }

    @Test
    void theRemarkGoesBackToTheWorkerWithTheTextItIsAbout() {
        var worker = ScriptedModel.saying("The best anvil!", "An anvil of 80 kg.");
        var critic = ScriptedModel.saying("No praise, name the weight", "OK");

        assertThat(new Supervisor(worker, critic, 3).haveWritten(TASK))
                .isEqualTo(new Reviewed("An anvil of 80 kg.", true, ""));
        assertThat(worker.prompts().getLast()).contains(TASK, "The best anvil!", "No praise, name the weight");
    }

    @Test
    void aCriticWhoIsNeverContentDoesNotKeepThemBusyForEver() {
        var worker = ScriptedModel.saying("one", "two");
        var critic = ScriptedModel.saying("too short", "too long");

        assertThat(new Supervisor(worker, critic, 2).haveWritten(TASK))
                .isEqualTo(new Reviewed("two", false, "too long"));
    }

    @Test
    void whatIsNotAClearConsentIsNone() {
        var critic = ScriptedModel.saying("OK, but the weight is wrong");

        assertThat(new Supervisor(ScriptedModel.saying("one"), critic, 1)
                        .haveWritten(TASK)
                        .approved())
                .isFalse();
    }

    @Test
    void withoutARoundThereIsNoSupervision() {
        assertThatThrownBy(() -> new Supervisor(prompt -> "", prompt -> "OK", 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
