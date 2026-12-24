package de.ibikus.appa.hephaestus.modernjava.patterns.flyweight;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.java09.Material;
import java.math.BigDecimal;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class MaterialShelfTest {

    private final AtomicInteger loads = new AtomicInteger();
    private final MaterialShelf shelf = new MaterialShelf(code -> {
        loads.incrementAndGet();
        return new Material(code, "Material " + code, new BigDecimal("4.80"));
    });

    @Test
    void tenThousandBilletsShareTwoMaterials() {
        List<Billet> billets = IntStream.range(0, 10_000)
                .mapToObj(i -> new Billet(shelf.material(i % 2 == 0 ? "STL" : "BRZ"), i))
                .toList();

        var instances = new IdentityHashMap<Material, Boolean>();
        billets.forEach(billet -> instances.put(billet.material(), true));

        assertThat(instances).hasSize(2);
        assertThat(loads).hasValue(2);
        assertThat(billets.get(42).weightGrams()).isEqualTo(42);
    }

    @Test
    void threadsAskingAtTheSameTimeGetTheSameInstance() throws Exception {
        int threads = 50;
        var start = new CyclicBarrier(threads);
        Callable<Material> ask = () -> {
            start.await(5, TimeUnit.SECONDS);
            return shelf.material("STL");
        };
        var answers = new IdentityHashMap<Material, Boolean>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var answer : executor.invokeAll(
                    IntStream.range(0, threads).mapToObj(i -> ask).toList())) {
                answers.put(answer.get(), true);
            }
        }

        assertThat(answers).hasSize(1);
        assertThat(loads).hasValue(1);
    }
}
