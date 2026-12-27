package de.ibikus.appa.hephaestus.modernjava.patterns.halfsync;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class FurnaceWatchTest {

    private final List<Reading> logbook = new CopyOnWriteArrayList<>();

    private static void send(FurnaceWatch watch, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        try (var sensor = new DatagramSocket()) {
            sensor.send(new DatagramPacket(bytes, bytes.length, InetAddress.getLoopbackAddress(), watch.port()));
        }
    }

    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        while (!condition.getAsBoolean()) {
            Thread.sleep(5);
        }
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The slow half stands still, and the fast half goes on receiving. */
    @Test
    void blockedWorkersDoNotStopTheReceiver() throws Exception {
        var release = new CountDownLatch(1);
        try (var watch = new FurnaceWatch(1, 10, reading -> {
            awaitQuietly(release);
            logbook.add(reading);
        })) {
            for (int i = 0; i < 5; i++) {
                send(watch, "furnace-1 " + (800 + i));
            }
            waitUntil(() -> watch.received() == 5);

            assertThat(logbook).isEmpty();
            release.countDown();
        }

        assertThat(logbook).extracting(Reading::celsius).containsExactly(800, 801, 802, 803, 804);
    }

    /** The receiver may not wait for room in the queue: that would block the half that must never block. */
    @Test
    void whatDoesNotFitIntoTheQueueIsCountedAndDropped() throws Exception {
        var working = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var watch = new FurnaceWatch(1, 2, reading -> {
            working.countDown();
            awaitQuietly(release);
            logbook.add(reading);
        })) {
            send(watch, "furnace-1 800");
            working.await();
            for (int i = 1; i <= 4; i++) {
                send(watch, "furnace-1 " + (800 + i));
            }
            waitUntil(() -> watch.received() == 5);

            assertThat(watch.dropped()).isEqualTo(2);
            release.countDown();
        }

        assertThat(logbook).extracting(Reading::celsius).containsExactly(800, 801, 802);
    }

    @Test
    void severalWorkersBlockSideBySide() throws Exception {
        var bothBusy = new CountDownLatch(2);
        try (var watch = new FurnaceWatch(2, 10, reading -> {
            bothBusy.countDown();
            awaitQuietly(bothBusy);
            LockSupport.parkNanos(100_000_000); // closing has to wait for this
            logbook.add(reading);
        })) {
            send(watch, "furnace-1 800");
            send(watch, "furnace-2 900");
            waitUntil(() -> watch.received() == 2);
        }

        assertThat(logbook).hasSize(2);
    }

    @Test
    void closingFreesThePort() throws IOException {
        var watch = new FurnaceWatch(1, 10, logbook::add);
        int port = watch.port();
        watch.close();

        try (var next = new DatagramSocket(port, InetAddress.getLoopbackAddress())) {
            assertThat(next.getLocalPort()).isEqualTo(port);
        }
    }

    @Test
    void neitherANonsenseMessageNorAFailedWorkerEndsTheWatch() throws Exception {
        try (var watch = new FurnaceWatch(1, 10, reading -> {
            if (reading.celsius() > 1_500) {
                throw new IllegalStateException("the furnace melted");
            }
            logbook.add(reading);
        })) {
            send(watch, "hello");
            send(watch, "furnace-1 9999");
            send(watch, "furnace-1 820");
            waitUntil(() -> watch.received() == 3);
        }

        assertThat(logbook).containsExactly(new Reading("furnace-1", 820));
    }
}
