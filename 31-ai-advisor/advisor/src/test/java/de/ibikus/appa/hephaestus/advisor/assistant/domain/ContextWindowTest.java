package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ContextWindowTest {

    private final History history = new History(
            "SUMMARY " + "s".repeat(600),
            IntStream.range(0, 6)
                    .mapToObj(i -> new History.Message(History.Role.CUSTOMER, "MESSAGE" + i + " " + "m".repeat(600)))
                    .toList());
    private final Evidence evidence = Evidence.of(IntStream.range(0, 5)
            .mapToObj(i -> new Section("s#" + i, "T", "SECTION" + i + " " + "d".repeat(600)))
            .toList());

    @Test
    void nothingIsCutWhenItFits() {
        assertThat(fit(8_000)).contains("SUMMARY", "MESSAGE0", "MESSAGE5", "SECTION4", "QUESTION");
    }

    @Test
    void theOldestMessagesGoFirst() {
        assertThat(fit(2_200))
                .contains("SUMMARY", "MESSAGE5", "SECTION4", "QUESTION")
                .doesNotContain("MESSAGE0");
    }

    @Test
    void theQuestionAndTheBestEvidenceStay() {
        assertThat(fit(500)).contains("SECTION0", "QUESTION").doesNotContain("MESSAGE", "SUMMARY", "SECTION4");
        assertThat(fit(10)).contains("QUESTION").doesNotContain("SECTION");
    }

    private String fit(int tokens) {
        return new ContextWindow(tokens)
                .fit(
                        "RULES",
                        evidence,
                        history,
                        (shown, said) -> said.summary()
                                + String.join(
                                        "",
                                        said.messages().stream()
                                                .map(History.Message::text)
                                                .toList())
                                + String.join(
                                        "",
                                        shown.sections().stream()
                                                .map(Section::text)
                                                .toList())
                                + "QUESTION");
    }
}
