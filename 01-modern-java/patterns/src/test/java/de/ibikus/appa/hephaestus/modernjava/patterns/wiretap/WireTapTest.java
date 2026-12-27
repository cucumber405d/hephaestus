package de.ibikus.appa.hephaestus.modernjava.patterns.wiretap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class WireTapTest {

    private final List<String> forge = new ArrayList<>();
    private final List<String> audit = new CopyOnWriteArrayList<>();

    @Test
    void bothChannelsGetEveryMessageInOrder() {
        try (var tap = new WireTap<String>(forge::add, audit::add, 10)) {
            tap.accept("order-1");
            tap.accept("order-2");
        }

        assertThat(forge).containsExactly("order-1", "order-2");
        assertThat(audit).containsExactly("order-1", "order-2");
    }

    @Test
    void aFailingAuditDoesNotTouchTheForge() {
        try (var tap = new WireTap<String>(
                forge::add,
                message -> {
                    if (message.equals("order-1")) {
                        throw new IllegalStateException("the audit book is full");
                    }
                    audit.add(message);
                },
                10)) {
            tap.accept("order-1");
            tap.accept("order-2");
        }

        assertThat(forge).containsExactly("order-1", "order-2");
        assertThat(audit).containsExactly("order-2");
    }

    /** The audit does not move at all, and the forge still gets everything. The lost copies are counted. */
    @Test
    void aSlowAuditLosesCopiesInsteadOfStoppingTheForge() throws InterruptedException {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var tap = new WireTap<String>(
                forge::add,
                message -> {
                    started.countDown();
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                    audit.add(message);
                },
                1)) {
            tap.accept("order-1");
            assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
            tap.accept("order-2");
            tap.accept("order-3");
            tap.accept("order-4");
            tap.accept("order-5");

            assertThat(forge).hasSize(5);
            assertThat(tap.missed()).isEqualTo(3);
            release.countDown();
        }

        assertThat(audit).containsExactly("order-1", "order-2");
    }

    @Test
    void theAuditSeesAMessageThatBroughtTheForgeDown() {
        try (var tap = new WireTap<String>(
                message -> {
                    throw new IllegalStateException("the furnace is cold");
                },
                audit::add,
                10)) {
            assertThatThrownBy(() -> tap.accept("order-1")).hasMessage("the furnace is cold");
        }

        assertThat(audit).containsExactly("order-1");
    }
}
