package de.ibikus.appa.hephaestus.wf.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.wf.delivery.adapter.in.admin.Faults;
import de.ibikus.appa.hephaestus.wf.delivery.adapter.in.admin.Levers;
import de.ibikus.appa.hephaestus.wf.delivery.api.DeliveryActivities;
import de.ibikus.appa.hephaestus.wf.delivery.api.DeliveryRequest;
import de.ibikus.appa.hephaestus.wf.delivery.application.DeliveryLedger;
import io.temporal.activity.ActivityOptions;
import io.temporal.failure.ActivityFailure;
import io.temporal.failure.ApplicationFailure;
import io.temporal.testing.TestActivityEnvironment;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** The delivery activities (the Spring bean) through Temporal's test activity environment against a real PostgreSQL. */
@SpringBootTest(properties = "spring.temporal.test-server.enabled=true")
@Import(Containers.class)
class DeliveryActivitiesIT {

    @Autowired
    DeliveryActivities activities;

    @Autowired
    DeliveryLedger ledger;

    @Autowired
    Levers levers;

    TestActivityEnvironment env;
    DeliveryActivities stub;

    @BeforeEach
    void stub() {
        env = TestActivityEnvironment.newInstance();
        env.registerActivitiesImplementations(activities);
        stub = env.newActivityStub(
                DeliveryActivities.class,
                ActivityOptions.newBuilder()
                        .setStartToCloseTimeout(Duration.ofSeconds(10))
                        .build());
    }

    @AfterEach
    void reset() {
        levers.faults(Faults.NONE);
        env.close();
    }

    @Test
    void scheduleTwiceSchedulesOnce() {
        var request = new DeliveryRequest(UUID.randomUUID(), "alice");

        stub.schedule(request);
        stub.schedule(request);

        assertThat(ledger.status(request.orderId())).contains("SCHEDULED");
    }

    @Test
    void failCustomerIsNonRetryableDeliveryFailed() {
        levers.faults(new Faults(Set.of("gina"), 0, 0));
        var request = new DeliveryRequest(UUID.randomUUID(), "gina");

        assertThatThrownBy(() -> stub.schedule(request))
                .isInstanceOf(ActivityFailure.class)
                .cause()
                .isInstanceOfSatisfying(ApplicationFailure.class, failure -> {
                    assertThat(failure.getType()).isEqualTo(DeliveryActivities.FAILED);
                    assertThat(failure.isNonRetryable()).isTrue();
                    assertThat(failure.getOriginalMessage()).isEqualTo("no courier in the region");
                });
    }

    @Test
    void cancelBeforeScheduleBlocksLateSchedule() {
        var request = new DeliveryRequest(UUID.randomUUID(), "alice");

        stub.cancel(request);
        stub.schedule(request);

        assertThat(ledger.status(request.orderId())).contains("CANCELLED");
    }

    @Test
    void delayLeverSlowsSchedule() {
        levers.faults(new Faults(Set.of(), 0, 300));
        var request = new DeliveryRequest(UUID.randomUUID(), "alice");

        var started = System.nanoTime();
        stub.schedule(request);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isGreaterThanOrEqualTo(Duration.ofMillis(300));
    }
}
