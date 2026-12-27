package de.ibikus.appa.hephaestus.modernjava.patterns.leaderelection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class CandidateTest {

    private static final Duration TERM = Duration.ofSeconds(15);

    private volatile Instant now = Instant.parse("2026-12-25T10:00:00Z");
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

    private final LeaseStore store = new InMemoryLeaseStore();
    private final Candidate hans = new Candidate("Hans", store, TERM, clock);
    private final Candidate greta = new Candidate("Greta", store, TERM, clock);

    @Test
    void whoComesFirstLeadsAndTheOthersWait() {
        assertThat(hans.tryToLead()).hasValue(1);
        assertThat(greta.tryToLead()).isEmpty();
    }

    @Test
    void aLeaderThatRenewsInTimeStaysAndKeepsItsToken() {
        hans.tryToLead();
        for (int i = 0; i < 3; i++) {
            now = now.plus(TERM).minusMillis(1);
            assertThat(hans.tryToLead()).hasValue(1);
            assertThat(greta.tryToLead()).isEmpty();
        }
    }

    @Test
    void aLeaderThatFallsSilentIsReplacedWhenItsTermEnds() {
        hans.tryToLead();

        now = now.plus(TERM);

        assertThat(greta.tryToLead()).hasValue(2);
        assertThat(hans.tryToLead()).isEmpty();
    }

    @Test
    void whoWakesUpAfterItsTermIsElectedAnew() {
        hans.tryToLead();

        now = now.plus(TERM);

        assertThat(hans.tryToLead()).hasValue(2);
    }

    @Test
    void whoResignsMakesRoomAtOnceButOnlyForItself() {
        hans.tryToLead();
        greta.resign();
        assertThat(greta.tryToLead()).isEmpty();

        hans.resign();

        assertThat(greta.tryToLead()).hasValue(2);
    }

    /** The long pause: Hans had the lease when he looked, and lost it before he acted. The lease alone cannot help. */
    @Test
    void theOrderOfASleepingLeaderIsRefusedByItsToken() {
        var orders = new SupplierOrders();
        long tokenOfHans = hans.tryToLead().orElseThrow();
        orders.place(tokenOfHans, "20 bars of iron");
        orders.place(tokenOfHans, "5 bars of steel");
        now = now.plus(TERM);
        orders.place(greta.tryToLead().orElseThrow(), "10 bars of iron");

        assertThatThrownBy(() -> orders.place(tokenOfHans, "10 bars of iron"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("former leader");
        assertThat(orders.placed()).containsExactly("20 bars of iron", "5 bars of steel", "10 bars of iron");
    }

    /** Both have seen the free lease, Greta was faster: exactly the moment for which the store has to compare. */
    @Test
    void whoSawAnOldStateDoesNotWin() {
        var slow = new LeaseStore() {
            @Override
            public Optional<Lease> read() {
                var seen = store.read();
                greta.tryToLead();
                return seen;
            }

            @Override
            public boolean replace(Optional<Lease> seen, Lease next) {
                return store.replace(seen, next);
            }
        };

        assertThat(new Candidate("Hans", slow, TERM, clock).tryToLead()).isEmpty();
        assertThat(store.read().orElseThrow().holder()).isEqualTo("Greta");
    }

    @Test
    void ofTwentyAtTheSameTimeExactlyOneIsElected() throws Exception {
        for (int round = 0; round < 50; round++) {
            var race = new InMemoryLeaseStore();
            var start = new CyclicBarrier(20);
            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                var results = IntStream.range(0, 20)
                        .mapToObj(i -> executor.submit(() -> {
                            var candidate = new Candidate("smith-" + i, race, TERM, clock);
                            start.await();
                            return candidate.tryToLead();
                        }))
                        .toList();
                int leaders = 0;
                for (var result : results) {
                    if (result.get().equals(OptionalLong.of(1))) {
                        leaders++;
                    }
                }
                assertThat(leaders).isEqualTo(1);
            }
        }
    }
}
