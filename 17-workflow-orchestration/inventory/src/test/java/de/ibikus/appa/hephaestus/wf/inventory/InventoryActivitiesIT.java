package de.ibikus.appa.hephaestus.wf.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.wf.inventory.adapter.in.admin.Faults;
import de.ibikus.appa.hephaestus.wf.inventory.adapter.in.admin.Levers;
import de.ibikus.appa.hephaestus.wf.inventory.api.InventoryActivities;
import de.ibikus.appa.hephaestus.wf.inventory.api.Line;
import de.ibikus.appa.hephaestus.wf.inventory.api.StockRequest;
import de.ibikus.appa.hephaestus.wf.inventory.application.StockLedger;
import io.temporal.activity.ActivityOptions;
import io.temporal.failure.ActivityFailure;
import io.temporal.failure.ApplicationFailure;
import io.temporal.testing.TestActivityEnvironment;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** The stock activities (the Spring bean) through Temporal's test activity environment against a real PostgreSQL. */
@SpringBootTest(properties = "spring.temporal.test-server.enabled=true")
@Import(Containers.class)
class InventoryActivitiesIT {

    @Autowired
    InventoryActivities activities;

    @Autowired
    StockLedger ledger;

    @Autowired
    Levers levers;

    TestActivityEnvironment env;
    InventoryActivities stub;

    @BeforeEach
    void stub() {
        env = TestActivityEnvironment.newInstance();
        env.registerActivitiesImplementations(activities);
        stub = env.newActivityStub(
                InventoryActivities.class,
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
    void reserveAllLinesOrNothing() {
        var anvilsBefore = ledger.reserved("ANVIL-01");
        var request = new StockRequest(UUID.randomUUID(), List.of(new Line("ANVIL-01", 2), new Line("TONGS-01", 1)));

        assertThatThrownBy(() -> stub.reserve(request))
                .isInstanceOf(ActivityFailure.class)
                .cause()
                .isInstanceOfSatisfying(ApplicationFailure.class, failure -> {
                    assertThat(failure.getType()).isEqualTo(InventoryActivities.UNAVAILABLE);
                    assertThat(failure.isNonRetryable()).isTrue();
                    assertThat(failure.getOriginalMessage()).isEqualTo("out of stock: TONGS-01");
                });
        assertThat(ledger.reserved("ANVIL-01")).isEqualTo(anvilsBefore);
    }

    @Test
    void reserveTwiceTakesOnce() {
        var before = ledger.reserved("HAMMER-01");
        var request = new StockRequest(UUID.randomUUID(), List.of(new Line("HAMMER-01", 1)));

        stub.reserve(request);
        stub.reserve(request);

        assertThat(ledger.reserved("HAMMER-01")).isEqualTo(before + 1);
    }

    @Test
    void releaseBeforeReserveBlocksLateReserve() {
        var before = ledger.reserved("HAMMER-01");
        var request = new StockRequest(UUID.randomUUID(), List.of(new Line("HAMMER-01", 1)));

        stub.release(request);
        stub.reserve(request);

        assertThat(ledger.reserved("HAMMER-01")).isEqualTo(before);
        assertThat(ledger.status(request.orderId())).contains("RELEASED");
    }

    @Test
    void releaseGivesStockBack() {
        var before = ledger.reserved("HAMMER-01");
        var request = new StockRequest(UUID.randomUUID(), List.of(new Line("HAMMER-01", 3)));

        stub.reserve(request);
        stub.release(request);

        assertThat(ledger.reserved("HAMMER-01")).isEqualTo(before);
        assertThat(ledger.status(request.orderId())).contains("RELEASED");
    }
}
