package de.ibikus.appa.hephaestus.modernjava.patterns.pipesfilters;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class PipelineTest {

    private static <I, O> List<O> run(Pipeline<I, O> pipeline, List<I> input) {
        var end = new Pipe<O>(4);
        var start = pipeline.into(end);
        Thread.ofVirtual().start(() -> {
            input.forEach(start::send);
            start.close();
        });
        var results = new ArrayList<O>();
        for (var next = end.receive(); next.isPresent(); next = end.receive()) {
            results.add(next.get());
        }
        return results;
    }

    @Test
    void everyFilterDoesOneThingAndTheChainDoesTheRest() {
        var pipeline = Pipeline.of(PriceLines.parse())
                .then(PriceLines.notAbove(Money.eur("12.50")))
                .then(PriceLines.describe());

        assertThat(run(pipeline, List.of("iron;12.50", "gold;900.00", "coal;3.00")))
                .containsExactly("iron for 12.50 EUR", "coal for 3.00 EUR");
    }

    @Test
    void theSameFiltersCanBePutTogetherDifferently() {
        var withoutLimit = Pipeline.of(PriceLines.parse()).then(PriceLines.describe());

        assertThat(run(withoutLimit, List.of("gold;900.00"))).containsExactly("gold for 900.00 EUR");
    }

    @Test
    void aFilterMayMakeSeveralMessagesOutOfOne() {
        Filter<String, String> lines = (file, out) -> file.lines().forEach(out);

        assertThat(run(Pipeline.of(lines).then(PriceLines.parse()), List.of("iron;1.00\ncoal;2.00")))
                .extracting(Offer::material)
                .containsExactly("iron", "coal");
    }

    @Test
    void aBrokenLineCostsOnlyItself() {
        assertThat(run(Pipeline.of(PriceLines.parse()), List.of("iron;1.00", "no price", "coal;2.00")))
                .extracting(Offer::material)
                .containsExactly("iron", "coal");
    }

    /** Filters work side by side: the first result is out while the input is still open. */
    @Test
    void theFirstResultDoesNotWaitForTheLastInput() {
        var end = new Pipe<Offer>(4);
        var start = Pipeline.of(PriceLines.parse()).into(end);

        start.send("iron;1.00");
        assertThat(end.receive()).map(Offer::material).contains("iron");

        start.close();
        assertThat(end.receive()).isEmpty();
    }

    /** Nobody reads the end, so the pipes fill up and the sender stops instead of filling the memory. */
    @Test
    void aSlowEndSlowsTheBeginning() throws InterruptedException {
        var end = new Pipe<Offer>(1);
        var start = Pipeline.of(PriceLines.parse()).into(end);
        var allSent = new CountDownLatch(1);
        Thread.ofVirtual().start(() -> {
            IntStream.range(0, 1_000).forEach(i -> start.send("iron;" + i));
            start.close();
            allSent.countDown();
        });

        assertThat(allSent.await(300, TimeUnit.MILLISECONDS)).isFalse();

        int received = 0;
        while (end.receive().isPresent()) {
            received++;
        }
        assertThat(received).isEqualTo(1_000);
        assertThat(allSent.await(10, TimeUnit.SECONDS)).isTrue();
    }
}
