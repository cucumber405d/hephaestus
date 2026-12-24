package de.ibikus.appa.hephaestus.modernjava.patterns.workerthread;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class ForgeCrewTest {

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("timed out");
            }
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void theSameFewThreadsDoAllTheJobsAndWorkSideBySide() {
        Set<Thread> threads = ConcurrentHashMap.newKeySet();
        List<Integer> meetings = new CopyOnWriteArrayList<>();
        var bothBusy = new CyclicBarrier(2);
        try (var crew = new ForgeCrew(2, 100)) {
            for (int i = 0; i < 100; i++) {
                assertThat(crew.offer(() -> {
                            threads.add(Thread.currentThread());
                            try {
                                meetings.add(bothBusy.await(10, TimeUnit.SECONDS));
                            } catch (Exception e) {
                                throw new IllegalStateException(e);
                            }
                        }))
                        .isTrue();
            }
        }

        assertThat(threads).hasSize(2);
        assertThat(meetings).hasSize(100);
    }

    @Test
    void aFullQueueRefusesTheNextJob() {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var crew = new ForgeCrew(1, 2)) {
            crew.offer(() -> {
                started.countDown();
                await(release);
            });
            await(started);

            assertThat(crew.offer(() -> {})).isTrue();
            assertThat(crew.offer(() -> {})).isTrue();
            assertThat(crew.offer(() -> {})).isFalse();
            release.countDown();
        }
    }

    @Test
    void closingFinishesTheAcceptedJobsAndTakesNoNewOnes() throws InterruptedException {
        var done = new CopyOnWriteArrayList<Integer>();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var crew = new ForgeCrew(1, 3);
        crew.offer(() -> {
            started.countDown();
            await(release);
            done.add(0);
        });
        await(started);
        for (int i = 1; i <= 3; i++) {
            int job = i;
            crew.offer(() -> done.add(job));
        }

        var closing = Thread.ofVirtual().start(crew::close);
        release.countDown();
        closing.join();

        assertThat(done).containsExactly(0, 1, 2, 3);
        assertThat(crew.offer(() -> done.add(100))).isFalse();
        crew.close(); // a second close returns
    }

    @Test
    void anInterruptedCloseStillWaitsForTheJobs() {
        var done = new CountDownLatch(3);
        var crew = new ForgeCrew(1, 3);
        for (int i = 0; i < 3; i++) {
            crew.offer(done::countDown);
        }

        Thread.currentThread().interrupt();
        crew.close();

        assertThat(Thread.interrupted()).isTrue(); // the caller still learns about it, and the flag is cleared here
        assertThat(done.getCount()).isZero();
    }

    @Test
    void aFailedOrInterruptedJobDoesNotCostAWorker() {
        var done = new CountDownLatch(1);
        try (var crew = new ForgeCrew(1, 5)) {
            crew.offer(() -> {
                throw new IllegalStateException("the blade broke");
            });
            crew.offer(() -> Thread.currentThread().interrupt());
            crew.offer(done::countDown);
        }

        assertThat(done.getCount()).isZero();
    }
}
