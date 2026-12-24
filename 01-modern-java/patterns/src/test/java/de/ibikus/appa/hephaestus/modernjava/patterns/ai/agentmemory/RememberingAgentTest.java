package de.ibikus.appa.hephaestus.modernjava.patterns.ai.agentmemory;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.ScriptedModel;
import org.junit.jupiter.api.Test;

class RememberingAgentTest {

    private final LongTermMemory memory = new LongTermMemory();

    private String promptFor(String customer, String question) {
        var model = ScriptedModel.saying("an answer");
        assertThat(new RememberingAgent(model, memory).answer(customer, question))
                .isEqualTo("an answer");
        return model.prompts().getFirst();
    }

    private void sessionOf(String customer, String conversation, String worthKeeping) {
        var model = ScriptedModel.saying(worthKeeping);
        new RememberingAgent(model, memory).endSession(customer, conversation);
        assertThat(model.prompts().getFirst()).contains(conversation);
    }

    @Test
    void aNewSessionKnowsWhatAnEarlierOneFoundOut() {
        sessionOf("Anna", "I am left-handed, by the way.", "Nothing else matters.\nhand : left-handed: always");

        assertThat(promptFor("Anna", "Which hand is the knife for?"))
                .contains("Known: [hand: left-handed: always]", "Question: Which hand is the knife for?");
    }

    @Test
    void whatOneCustomerSaidNoOtherHears() {
        memory.remember("Anna", "hand", "left-handed");

        assertThat(promptFor("Boris", "Which hand is the knife for?")).contains("Known: []");
    }

    @Test
    void aCorrectionReplacesTheOldFact() {
        memory.remember("Anna", "steel", "likes C45");
        sessionOf("Anna", "No, I prefer C60 now.", "steel: likes C60");

        assertThat(memory.recall("Anna", "Which STEEL?", 5)).containsExactly("steel: likes C60");
    }

    @Test
    void onlyWhatHasToDoWithTheQuestionIsRecalledTheClosestFirst() {
        memory.remember("Anna", "wood", "a handle of oak");
        memory.remember("Anna", "knife", "blade of 20 cm, handle of ash");
        memory.remember("Anna", "delivery", "only in the evening, for the bell is broken");

        var question = "What handle for the knife?";
        assertThat(memory.recall("Anna", question, 5))
                .containsExactly("knife: blade of 20 cm, handle of ash", "wood: a handle of oak");
        assertThat(memory.recall("Anna", question, 1)).containsExactly("knife: blade of 20 cm, handle of ash");
    }

    @Test
    void thePromptGetsThreeFactsAtMost() {
        for (var topic : new String[] {"anvil", "bench", "clamp", "drill"}) {
            memory.remember("Anna", topic, "stands in the workshop");
        }

        assertThat(promptFor("Anna", "What is in my workshop?"))
                .contains("anvil", "bench", "clamp")
                .doesNotContain("drill");
    }

    @Test
    void aForgottenCustomerIsAStranger() {
        memory.remember("Anna", "hand", "left-handed");
        memory.remember("Boris", "hand", "right-handed");

        memory.forget("Anna");

        assertThat(memory.recall("Anna", "Which hand?", 5)).isEmpty();
        assertThat(memory.recall("Boris", "Which hand?", 5)).hasSize(1);
    }
}
