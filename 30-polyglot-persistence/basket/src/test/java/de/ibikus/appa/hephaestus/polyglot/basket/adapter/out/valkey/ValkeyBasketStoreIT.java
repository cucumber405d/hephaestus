package de.ibikus.appa.hephaestus.polyglot.basket.adapter.out.valkey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import de.ibikus.appa.hephaestus.polyglot.basket.ValkeyTestcontainers;
import de.ibikus.appa.hephaestus.polyglot.basket.application.port.out.BasketStore;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.BasketId;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.InvalidQuantityException;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.QuantityChange;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import(ValkeyTestcontainers.class)
class ValkeyBasketStoreIT {

    private static final int BUYERS = 50;
    private static final Duration TTL = Duration.ofMinutes(30);

    @Autowired
    BasketStore baskets;

    @Autowired
    StringRedisTemplate valkey;

    private final BasketId basket = new BasketId(UUID.randomUUID());
    private final UUID hammer = UUID.randomUUID();
    private final UUID tongs = UUID.randomUUID();

    @Test
    void addsAndRemovesPieces() {
        assertThat(change(hammer, 2)).isEqualTo(Map.of(hammer, 2));
        assertThat(change(tongs, 1)).isEqualTo(Map.of(hammer, 2, tongs, 1));
        assertThat(change(hammer, -1)).isEqualTo(Map.of(hammer, 1, tongs, 1));
        assertThat(baskets.find(basket)).isEqualTo(Map.of(hammer, 1, tongs, 1));
    }

    @Test
    void parallelChangesLoseNothing() throws Exception {
        inParallel(() -> change(hammer, 1));

        assertThat(baskets.find(basket)).isEqualTo(Map.of(hammer, BUYERS));
    }

    /** The same with the obvious code. It proves that the test above is able to fail. */
    @Test
    void readModifyWriteLosesUpdates() throws Exception {
        change(hammer, 1);
        var everybodyHasRead = new CyclicBarrier(BUYERS);

        inParallel(() -> {
            var hash = valkey.<String, String>opsForHash();
            int quantity = Integer.parseInt(hash.get(key(), hammer.toString()));
            everybodyHasRead.await();
            hash.put(key(), hammer.toString(), Integer.toString(quantity + 1));
            return null;
        });

        assertThat(baskets.find(basket)).isEqualTo(Map.of(hammer, 2));
    }

    @Test
    void quantityBelowZeroRemovesTheItem() {
        change(hammer, 2);
        change(tongs, 1);

        assertThat(change(hammer, -5)).isEqualTo(Map.of(tongs, 1));
        assertThat(change(tongs, -1)).isEmpty();
        assertThat(valkey.hasKey(key())).isFalse();
    }

    @Test
    void quantityAbove999IsRejected() {
        change(hammer, 999);

        assertThatThrownBy(() -> change(hammer, 1)).isInstanceOf(InvalidQuantityException.class);

        assertThat(baskets.find(basket)).isEqualTo(Map.of(hammer, 999));
    }

    @Test
    void everyAccessExtendsTheTtl() {
        change(hammer, 1);
        assertThat(timeToLive()).isGreaterThan(TTL.minusMinutes(1)).isLessThanOrEqualTo(TTL);

        valkey.expire(key(), Duration.ofSeconds(20));
        baskets.find(basket);
        assertThat(timeToLive()).isGreaterThan(TTL.minusMinutes(1));

        valkey.expire(key(), Duration.ofSeconds(20));
        change(hammer, 1);
        assertThat(timeToLive()).isGreaterThan(TTL.minusMinutes(1));
    }

    @Test
    void expiredBasketIsEmpty() {
        change(hammer, 1);
        valkey.expire(key(), Duration.ofMillis(100));

        // Not with find: it would start the time to live again
        await().atMost(Duration.ofSeconds(5)).until(() -> !valkey.hasKey(key()));

        assertThat(baskets.find(basket)).isEmpty();
    }

    @Test
    void deletedBasketIsEmpty() {
        change(hammer, 1);

        baskets.delete(basket);

        assertThat(baskets.find(basket)).isEmpty();
    }

    private Map<UUID, Integer> change(UUID item, int delta) {
        return baskets.change(basket, new QuantityChange(item, delta));
    }

    private String key() {
        return "basket:" + basket.value();
    }

    private Duration timeToLive() {
        return Duration.ofSeconds(valkey.getExpire(key()));
    }

    private static void inParallel(Callable<?> work) throws Exception {
        try (var pool = Executors.newFixedThreadPool(BUYERS)) {
            var running = new ArrayList<Future<?>>();
            for (int i = 0; i < BUYERS; i++) {
                running.add(pool.submit(work));
            }
            for (var future : running) {
                future.get();
            }
        }
    }
}
