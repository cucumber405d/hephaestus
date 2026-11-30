package de.ibikus.appa.hephaestus.wf.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.wf.payment.adapter.in.admin.Faults;
import de.ibikus.appa.hephaestus.wf.payment.adapter.in.admin.Levers;
import de.ibikus.appa.hephaestus.wf.payment.api.PaymentActivities;
import de.ibikus.appa.hephaestus.wf.payment.api.PaymentRequest;
import de.ibikus.appa.hephaestus.wf.payment.application.PaymentLedger;
import io.temporal.activity.ActivityOptions;
import io.temporal.failure.ActivityFailure;
import io.temporal.failure.ApplicationFailure;
import io.temporal.testing.TestActivityEnvironment;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * The activity implementation (the Spring bean) called through Temporal's test activity environment against a real
 * PostgreSQL: one attempt per call, failures arrive as {@link ActivityFailure} like in a workflow.
 */
@SpringBootTest(properties = "spring.temporal.test-server.enabled=true")
@Import(Containers.class)
class PaymentActivitiesIT {

    @Autowired
    PaymentActivities activities;

    @Autowired
    PaymentLedger ledger;

    @Autowired
    Levers levers;

    TestActivityEnvironment env;
    PaymentActivities stub;

    @BeforeEach
    void stub() {
        env = TestActivityEnvironment.newInstance();
        env.registerActivitiesImplementations(activities);
        stub = env.newActivityStub(
                PaymentActivities.class,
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
    void reserveWithinLimitReservesOnce() {
        var customer = "carol-" + UUID.randomUUID();
        var request = new PaymentRequest(UUID.randomUUID(), customer, new BigDecimal("120.00"));

        stub.reserve(request);
        stub.reserve(request);

        assertThat(ledger.reserved(customer)).isEqualByComparingTo("120.00");
    }

    @Test
    void reserveOverLimitIsNonRetryableDecline() {
        var request = new PaymentRequest(UUID.randomUUID(), "bob", new BigDecimal("120.00"));

        assertThatThrownBy(() -> stub.reserve(request))
                .isInstanceOf(ActivityFailure.class)
                .cause()
                .isInstanceOfSatisfying(ApplicationFailure.class, failure -> {
                    assertThat(failure.getType()).isEqualTo(PaymentActivities.DECLINED);
                    assertThat(failure.isNonRetryable()).isTrue();
                    assertThat(failure.getOriginalMessage()).isEqualTo("credit limit exceeded");
                });
    }

    @Test
    void refundBeforeReserveBlocksLateReserve() {
        var customer = "dave-" + UUID.randomUUID();
        var request = new PaymentRequest(UUID.randomUUID(), customer, new BigDecimal("35.00"));

        stub.refund(request);
        stub.reserve(request);

        assertThat(ledger.reserved(customer)).isEqualByComparingTo("0");
        assertThat(ledger.status(request.orderId())).contains("REFUNDED");
    }

    @Test
    void refundGivesTheMoneyBack() {
        var customer = "erin-" + UUID.randomUUID();
        var request = new PaymentRequest(UUID.randomUUID(), customer, new BigDecimal("35.00"));

        stub.reserve(request);
        stub.refund(request);

        assertThat(ledger.reserved(customer)).isEqualByComparingTo("0");
        assertThat(ledger.status(request.orderId())).contains("REFUNDED");
    }

    @Test
    void transientLeverFailsThenSucceeds() {
        var customer = "frank-" + UUID.randomUUID();
        var request = new PaymentRequest(UUID.randomUUID(), customer, new BigDecimal("18.50"));
        levers.faults(new Faults(Set.of(), 2, 0));

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> stub.reserve(request))
                    .isInstanceOf(ActivityFailure.class)
                    .cause()
                    .isInstanceOfSatisfying(ApplicationFailure.class, failure -> {
                        assertThat(failure.getType()).isEqualTo(IllegalStateException.class.getName());
                        assertThat(failure.isNonRetryable()).isFalse();
                    });
        }
        stub.reserve(request);

        assertThat(ledger.reserved(customer)).isEqualByComparingTo("18.50");
    }
}
