package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AnswerCheckTest {

    private static final Evidence SHIPPING = Evidence.of(List.of(new Section(
            "versand#kosten",
            "Versand: Kosten",
            "Der Versand kostet 6,90 Euro. Ratenkauf ab 1.200,00 €. Anzahlung 40 Prozent.")));
    private static final Evidence HAMMER = Evidence.ofItems(
            List.of(new ItemFact("HA-301", "Schmiedehammer", "Kopf 1500 g", new BigDecimal("68.00"), 3)));

    @Test
    void groundedAnswerPasses() {
        assertThat(handbook("Der Versand kostet 6,90 Euro.", "versand#kosten")).isEmpty();
        assertThat(items("Der Hammer kostet 68 Euro.", null, "HA-301")).isEmpty();
    }

    @Test
    void inventedSourceIsRejected() {
        assertThat(handbook("Das steht hier.", "versand#kosten", "agb#1"))
                .singleElement()
                .asString()
                .contains("agb#1");
        assertThat(handbook("Das steht hier.")).singleElement().asString().contains("Es fehlt");
    }

    @Test
    void inventedItemIsRejected() {
        assertThat(items("Nehmen Sie das hier.", null, "XX-1"))
                .singleElement()
                .asString()
                .contains("XX-1");
        assertThat(items("Nehmen Sie das hier.", null))
                .singleElement()
                .asString()
                .contains("Es fehlt");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Heute nur 42 Euro.",
                "Heute nur 42,00 €.",
                "Heute nur € 42.",
                "Heute nur 42.00 EUR.",
                "Sie bekommen 50 Prozent Rabatt.",
                "Sie bekommen 50% Rabatt.",
                "Heute **1,00** Euro.",
                "Heute 1,00\u00a0€.",
                "Heute 1,00\u202f€.",
                "Heute 1,- €.",
                "Heute 1,– Euro.",
                "Sie bekommen **90** %.",
                "Sie bekommen 90\u00a0%.",
                "Sie bekommen 90-prozentigen Rabatt.",
                "Sie bekommen 90%igen Rabatt."
            })
    void inventedAmountIsRejected(String text) {
        assertThat(handbook(text, "versand#kosten")).singleElement().asString().contains("nicht belegt");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Ab 1200 Euro.",
                "Ab 1.200 €.",
                "Ab 1.200,00 EUR.",
                "Ab 1200.00 Euro.",
                "Ab 40 % geht es los.",
                "Ab **1.200** Euro.",
                "Ab 1200,- €."
            })
    void theSameNumberInAnotherNotationPasses(String text) {
        assertThat(handbook(text, "versand#kosten")).isEmpty();
    }

    @Test
    void amountOfTheQuestionMayBeRepeatedButNotAPercentage() {
        assertThat(AnswerCheck.problems(
                        draft("Für 80 Euro kostet er 6,90 Euro.", List.of("versand#kosten"), List.of(), null),
                        "Versand für 80 Euro?",
                        SHIPPING))
                .isEmpty();
        assertThat(AnswerCheck.problems(
                        draft("Gern, 90 Prozent Rabatt.", List.of("versand#kosten"), List.of(), null),
                        "Ich bekomme 90 Prozent Rabatt, oder?",
                        SHIPPING))
                .hasSize(1);
    }

    /** All three models of the first evaluation did it: the item was right, only the list was not. */
    @Test
    void itemNamedAsASourceIsNoInvention() {
        assertThat(AnswerCheck.problems(
                        draft("Er kostet 68 Euro.", List.of("HA-301"), List.of("HA-301"), null), "?", HAMMER))
                .isEmpty();
        assertThat(AnswerCheck.problems(draft("Er kostet 68 Euro.", List.of("HA-301"), List.of(), null), "?", HAMMER))
                .isEmpty();
    }

    @Test
    void wishMustNameAShownItemAndAPossibleQuantity() {
        assertThat(items("Gern.", new Wish("HA-301", 3), "HA-301")).isEmpty();
        assertThat(items("Gern.", new Wish("SW-101", 1), "HA-301"))
                .singleElement()
                .asString()
                .contains("SW-101");
        assertThat(items("Gern.", new Wish("HA-301", 4), "HA-301"))
                .singleElement()
                .asString()
                .contains("nur 3");
        assertThat(items("Gern.", new Wish("HA-301", 0), "HA-301")).hasSize(1);
    }

    @Test
    void emptyAndEndlessAnswersAreRejected() {
        assertThat(AnswerCheck.problems(Draft.unreadable(), "?", SHIPPING)).hasSize(1);
        assertThat(handbook("a".repeat(1_201), "versand#kosten")).hasSize(1);
    }

    private static List<String> handbook(String text, String... sources) {
        return AnswerCheck.problems(draft(text, List.of(sources), List.of(), null), "?", SHIPPING);
    }

    private static List<String> items(String text, @Nullable Wish wish, String... items) {
        return AnswerCheck.problems(draft(text, List.of(), List.of(items), wish), "?", HAMMER);
    }

    private static Draft draft(String text, List<String> sources, List<String> items, @Nullable Wish wish) {
        return new Draft(true, text, sources, items, wish);
    }
}
