package de.ibikus.appa.hephaestus.modernjava.patterns.actor;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.patterns.actor.StockKeeper.Count;
import de.ibikus.appa.hephaestus.modernjava.patterns.actor.StockKeeper.Deliver;
import de.ibikus.appa.hephaestus.modernjava.patterns.actor.StockKeeper.Take;
import de.ibikus.appa.hephaestus.modernjava.patterns.actor.StockKeeper.Taken;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class StockKeeperTest {

    private static int count(StockKeeper keeper, String product) {
        var answer = new CompletableFuture<Integer>();
        keeper.tell(new Count(product, answer::complete));
        return answer.join();
    }

    /** A plain HashMap without a lock, a thousand customers at once, and not one sword too many is given away. */
    @Test
    void theLastPieceIsGivenAwayOnce() {
        var taken = new CopyOnWriteArrayList<Taken>();
        try (var keeper = new StockKeeper()) {
            assertThat(keeper.tell(new Deliver("sword", 100))).isTrue();
            try (var customers = Executors.newVirtualThreadPerTaskExecutor()) {
                for (int i = 0; i < 1_000; i++) {
                    customers.execute(() -> keeper.tell(new Take("sword", taken::add)));
                }
            }
            assertThat(count(keeper, "sword")).isZero();
        }

        assertThat(taken).hasSize(1_000);
        assertThat(taken.stream().filter(Taken::given)).hasSize(100);
    }

    @Test
    void anActorTalksToAnotherOneByMessagesOnly() throws InterruptedException {
        var forged = new CopyOnWriteArrayList<String>();
        var done = new CountDownLatch(2);
        try (var keeper = new StockKeeper();
                var smith = new Actor<Taken>(answer -> {
                    forged.add(answer.product() + (answer.given() ? " forged" : " postponed"));
                    done.countDown();
                })) {
            keeper.tell(new Deliver("iron", 1));
            keeper.tell(new Take("iron", smith::tell));
            keeper.tell(new Take("gold", smith::tell));
            done.await();
        }

        assertThat(forged).containsExactly("iron forged", "gold postponed");
    }

    /** The behaviour would be broken by a second thread; the mailbox never lets one in. */
    @Test
    void messagesAreHandledOneAtATime() {
        var inside = new AtomicInteger();
        var most = new AtomicInteger();
        var handled = new AtomicInteger();
        try (var actor = new Actor<Integer>(message -> {
            most.accumulateAndGet(inside.incrementAndGet(), Math::max);
            LockSupport.parkNanos(1_000); // room for a second thread, if there were one
            inside.decrementAndGet();
            handled.incrementAndGet();
        })) {
            try (var senders = Executors.newVirtualThreadPerTaskExecutor()) {
                for (int i = 0; i < 500; i++) {
                    int message = i;
                    senders.execute(() -> actor.tell(message));
                }
            }
        }

        assertThat(handled).hasValue(500);
        assertThat(most).hasValue(1);
    }

    /** {@code tell} is not a call: the sender goes on while the actor is still busy. */
    @Test
    void theSenderDoesNotWait() {
        var release = new CountDownLatch(1);
        List<String> handled = new CopyOnWriteArrayList<>();
        try (var actor = new Actor<String>(message -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            handled.add(message);
        })) {
            assertThat(actor.tell("first")).isTrue();
            assertThat(actor.tell("second")).isTrue();
            assertThat(handled).isEmpty();
            release.countDown();
        }

        assertThat(handled).containsExactly("first", "second");
    }

    @Test
    void aFailedMessageDoesNotEndTheActor() {
        try (var keeper = new StockKeeper()) {
            keeper.tell(new Deliver("sword", 1));
            keeper.tell(new Take("sword", answer -> {
                throw new IllegalStateException("the customer has left");
            }));
            keeper.tell(new Deliver("sword", 5));

            assertThat(count(keeper, "sword")).isEqualTo(5);
        }
    }

    @Test
    void aClosedActorTakesNoMessages() {
        var keeper = new StockKeeper();
        keeper.close();

        assertThat(keeper.tell(new Deliver("sword", 1))).isFalse();
        keeper.close(); // a second close returns
    }
}
