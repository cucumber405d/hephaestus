package de.ibikus.appa.hephaestus.modernjava.patterns.ai.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PromptChooserTest {

    private final Map<String, Integer> used = new HashMap<>();

    /** Customers who find every n-th answer of a variant helpful; no luck involved, so the test always ends the same. */
    private void serve(PromptChooser chooser, int customers, Map<String, Integer> everyNth) {
        for (int i = 0; i < customers; i++) {
            var variant = chooser.next();
            int times = used.merge(variant, 1, Integer::sum);
            chooser.rate(variant, times % everyNth.get(variant) == 0);
        }
    }

    @Test
    void everyVariantIsTriedBeforeAnyIsJudged() {
        var chooser = new PromptChooser(List.of("short", "polite", "detailed"));

        for (var expected : List.of("short", "polite", "detailed")) {
            assertThat(chooser.next()).isEqualTo(expected);
            chooser.rate(expected, expected.equals("short"));
        }

        assertThat(chooser.next()).isEqualTo("short");
    }

    @Test
    void theVariantThatHelpsMoreIsUsedMoreAndMore() {
        var chooser = new PromptChooser(List.of("polite", "short"));

        serve(chooser, 100, Map.of("polite", 4, "short", 1));
        int early = used.get("short");
        serve(chooser, 900, Map.of("polite", 4, "short", 1));

        assertThat(early).isBetween(70, 95);
        assertThat(used.get("short") - early).isGreaterThan(850);
    }

    @Test
    void theOtherIsNeverGivenUpForGood() {
        var chooser = new PromptChooser(List.of("polite", "short"));

        serve(chooser, 100, Map.of("polite", 4, "short", 1));
        int early = used.get("polite");
        serve(chooser, 900, Map.of("polite", 4, "short", 1));

        assertThat(used.get("polite")).isGreaterThan(early);
    }

    @Test
    void onlyKnownVariantsAreRatedAndThereHasToBeOne() {
        assertThatThrownBy(() -> new PromptChooser(List.of("short")).rate("long", true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PromptChooser(List.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
