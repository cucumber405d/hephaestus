package de.ibikus.appa.hephaestus.modernjava.patterns.ai.answercache;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.ScriptedModel;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The vectors are written by hand, like the answers: what a real embedding finds similar is not tested here. */
class AnswerCacheTest {

    private static final String DELIVERY = "How long does delivery take?";
    private static final String PARAPHRASE = "When will my parcel arrive?";
    private static final String HARDENING = "What is hardening?";
    private static final String EXPRESS = "Is express possible?";
    private static final String URGENT = "I need it soon, can you deliver?";
    private static final String PRICE_1 = "Price of ANVIL-01?";
    private static final String PRICE_2 = "Price of ANVIL-02?";
    private static final Map<String, double[]> VECTORS = Map.of(
            DELIVERY, new double[] {3, 0},
            PARAPHRASE, new double[] {4, 1}, // cosine 0.97
            HARDENING, new double[] {0, 1},
            EXPRESS, new double[] {1, 1}, // cosine 0.71 to DELIVERY
            URGENT, new double[] {2, 1}, // 0.89 to DELIVERY, 0.95 to EXPRESS
            PRICE_1, new double[] {1, 1},
            PRICE_2, new double[] {1, 1});

    private Instant now = Instant.parse("2026-12-25T10:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    };

    private final ScriptedModel model = ScriptedModel.saying("first", "second", "third");

    private AnswerCache cache(double threshold) {
        return new AnswerCache(VECTORS::get, model, threshold, Duration.ofHours(1), clock);
    }

    @Test
    void theSameMeaningInOtherWordsCostsNoSecondCall() {
        var cache = cache(0.95);

        assertThat(cache.answer(DELIVERY, "v1")).isEqualTo("first");
        assertThat(cache.answer(PARAPHRASE, "v1")).isEqualTo("first");

        assertThat(model.prompts()).containsExactly(DELIVERY);
    }

    @Test
    void theThresholdDecidesWhatTheSameMeans() {
        var strict = cache(0.99);
        strict.answer(DELIVERY, "v1");
        assertThat(strict.answer(PARAPHRASE, "v1")).isEqualTo("second");
        assertThat(strict.answer(HARDENING, "v1")).isEqualTo("third");
    }

    @Test
    void ofSeveralNeighboursTheNearestAnswers() {
        var cache = cache(0.8);
        cache.answer(DELIVERY, "v1");
        cache.answer(EXPRESS, "v1");

        assertThat(cache.answer(URGENT, "v1")).isEqualTo("second");
        assertThat(model.prompts()).hasSize(2);
    }

    @Test
    void aThresholdOfOneStillKnowsTheVeryQuestion() {
        var cache = cache(1);
        cache.answer(DELIVERY, "v1");

        assertThat(cache.answer(DELIVERY, "v1")).isEqualTo("first");
    }

    @Test
    void anotherArticleIsAnotherQuestionHoweverCloseTheVectors() {
        var cache = cache(0.5);

        assertThat(cache.answer(PRICE_1, "v1")).isEqualTo("first");
        assertThat(cache.answer(PRICE_2, "v1")).isEqualTo("second");
        assertThat(cache.answer(PRICE_1, "v1")).isEqualTo("first");
    }

    @Test
    void aNewHandbookMakesOldAnswersWorthless() {
        var cache = cache(0.95);
        cache.answer(DELIVERY, "v1");

        assertThat(cache.answer(DELIVERY, "v2")).isEqualTo("second");
    }

    @Test
    void anAnswerLivesAsLongAsAgreedAndIsThenThrownAway() {
        var cache = cache(0.95);
        cache.answer(DELIVERY, "v1");

        now = now.plus(Duration.ofHours(1)).minusNanos(1);
        assertThat(cache.answer(DELIVERY, "v1")).isEqualTo("first");
        now = now.plusNanos(1);
        assertThat(cache.answer(DELIVERY, "v1")).isEqualTo("second");
        assertThat(cache.size()).isEqualTo(1);
    }
}
