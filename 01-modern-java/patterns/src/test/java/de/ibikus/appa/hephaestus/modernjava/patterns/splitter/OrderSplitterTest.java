package de.ibikus.appa.hephaestus.modernjava.patterns.splitter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import de.ibikus.appa.hephaestus.modernjava.java16.OrderLine;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrderSplitterTest {

    private static final Instant NINE = Instant.parse("2026-12-24T09:00:00Z");
    private static final Duration PATIENCE = Duration.ofSeconds(30);
    private static final List<OrderLine> LINES = List.of(
            new OrderLine("sword", 1, Money.eur("120.50")),
            new OrderLine("shield", 2, Money.eur("80.00")),
            new OrderLine("helmet", 3, Money.eur("60.00")));

    private final AnswerAggregator aggregator = new AnswerAggregator(PATIENCE);

    @Test
    void everyLineBecomesAMessageThatKnowsItsOrderAndPlace() {
        assertThat(OrderSplitter.split("order-1", LINES))
                .containsExactly(
                        new StockRequest("order-1", 1, "sword", 1),
                        new StockRequest("order-1", 2, "shield", 2),
                        new StockRequest("order-1", 3, "helmet", 3));
    }

    @Test
    void anOrderWithoutLinesIsRefused() {
        assertThatThrownBy(() -> OrderSplitter.split("order-1", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theResultAppearsWithTheLastAnswerInWhateverOrderTheyCome() {
        aggregator.expect("order-1", 3, NINE);

        assertThat(aggregator.add(new StockAnswer("order-1", 3, true))).isEmpty();
        assertThat(aggregator.add(new StockAnswer("order-1", 1, true))).isEmpty();
        var result = aggregator.add(new StockAnswer("order-1", 2, true)).orElseThrow();

        assertThat(result.answers()).extracting(StockAnswer::part).containsExactly(1, 2, 3);
        assertThat(result.missing()).isEmpty();
        assertThat(result.canBeMade()).isTrue();
    }

    @Test
    void answersOfDifferentOrdersDoNotMix() {
        aggregator.expect("order-1", 2, NINE);
        aggregator.expect("order-2", 1, NINE);
        aggregator.add(new StockAnswer("order-1", 1, true));

        var second = aggregator.add(new StockAnswer("order-2", 1, false)).orElseThrow();

        assertThat(second.orderId()).isEqualTo("order-2");
        assertThat(second.canBeMade()).isFalse();
        assertThat(aggregator.add(new StockAnswer("order-1", 2, true))).isPresent();
    }

    /** Brokers deliver twice: a repeated answer must not stand in for the missing one. */
    @Test
    void aRepeatedAnswerCountsOnce() {
        aggregator.expect("order-1", 2, NINE);
        aggregator.add(new StockAnswer("order-1", 1, true));

        assertThat(aggregator.add(new StockAnswer("order-1", 1, true))).isEmpty();
    }

    @Test
    void whenPatienceEndsTheResultNamesTheMissingParts() {
        aggregator.expect("order-1", 3, NINE);
        aggregator.add(new StockAnswer("order-1", 2, true));

        assertThat(aggregator.expire(NINE.plus(PATIENCE).minusMillis(1))).isEmpty();
        var late = aggregator.expire(NINE.plus(PATIENCE));

        assertThat(late).singleElement().satisfies(result -> {
            assertThat(result.answers()).containsExactly(new StockAnswer("order-1", 2, true));
            assertThat(result.missing()).containsExactly(1, 3);
            assertThat(result.canBeMade()).isFalse();
        });
        assertThat(aggregator.expire(NINE.plus(PATIENCE))).isEmpty();
    }

    /** The aggregator learns about the order from the splitter, not from the first answer: it may never come. */
    @Test
    void anOrderWithoutASingleAnswerExpiresToo() {
        aggregator.expect("order-1", 2, NINE);

        assertThat(aggregator.expire(NINE.plus(PATIENCE)))
                .singleElement()
                .satisfies(result -> assertThat(result.missing()).containsExactly(1, 2));
    }

    @Test
    void anAnswerAfterTheResultChangesNothing() {
        aggregator.expect("order-1", 1, NINE);
        aggregator.expire(NINE.plus(PATIENCE));

        assertThat(aggregator.add(new StockAnswer("order-1", 1, true))).isEmpty();
        assertThat(aggregator.expire(NINE.plus(PATIENCE.multipliedBy(2)))).isEmpty();
    }

    @Test
    void aPartTheOrderDoesNotHaveIsRefused() {
        aggregator.expect("order-1", 2, NINE);

        assertThatThrownBy(() -> aggregator.add(new StockAnswer("order-1", 3, true)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> aggregator.add(new StockAnswer("order-1", 0, true)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
