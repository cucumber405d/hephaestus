package de.ibikus.appa.hephaestus.monolith.modular.ordering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.monolith.modular.Containers;
import de.ibikus.appa.hephaestus.monolith.modular.forge.WorkOrderCompleted;
import de.ibikus.appa.hephaestus.monolith.modular.forge.WorkOrderFailed;
import de.ibikus.appa.hephaestus.monolith.modular.forge.WorkOrderRequested;
import de.ibikus.appa.hephaestus.monolith.modular.inventory.Inventory;
import de.ibikus.appa.hephaestus.monolith.modular.migration.ForgeRouting;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.PublishedEvents;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

/** Ordering alone: it asks Forge by event and reacts to Forge's outcomes; inventory and routing mocked. */
@ApplicationModuleTest
@Import(Containers.class)
class OrderingModuleTest {

    @Autowired
    Orders orders;

    @MockitoBean
    Inventory inventory;

    // Not cut over (a mock answers false): requests stay local
    @MockitoBean
    ForgeRouting routing;

    @Test
    void aCustomOrderAsksForgeByEvent(Scenario scenario) {
        scenario.stimulate(() -> orders.place(new OrderRequest("c1", null, true, "IRON-01", 2)))
                .andWaitForEventOfType(WorkOrderRequested.class)
                .toArriveAndVerify(e -> {
                    assertThat(e.material()).isEqualTo("IRON-01");
                    assertThat(e.quantity()).isEqualTo(2);
                });
    }

    @Test
    void forgesCompletionMakesTheOrderReady(Scenario scenario) {
        var id = orders.place(new OrderRequest("c1", null, true, "IRON-01", 1));
        scenario.publish(new WorkOrderCompleted(id, "WO-000001"))
                .andWaitForStateChange(() -> orders.get(id).status(), "READY"::equals)
                .andVerify(status -> assertThat(status).isEqualTo("READY"));
    }

    @Test
    void forgesFailureRejectsTheOrderWithForgesReason(Scenario scenario) {
        var id = orders.place(new OrderRequest("c1", null, true, "MITHRIL-01", 1));
        scenario.publish(new WorkOrderFailed(id, "WO-000002", "material not deliverable: MITHRIL-01"))
                .andWaitForStateChange(() -> orders.get(id).status(), "REJECTED"::equals)
                .andVerify(status ->
                        assertThat(orders.get(id).reason()).isEqualTo("material not deliverable: MITHRIL-01"));
    }

    // An order is checked before anything is stored or asked (global review, item 8)

    @Test
    void aCustomOrderWithoutAPositiveQuantityIsRefused(PublishedEvents events) {
        assertBadRequest(new OrderRequest("c1", null, true, "IRON-01", 0));
        assertBadRequest(new OrderRequest("c1", null, true, "IRON-01", -5));
        assertBadRequest(new OrderRequest("c1", null, true, "IRON-01", 1001));
        assertThat(events.ofType(WorkOrderRequested.class)).isEmpty();
    }

    @Test
    void aCustomOrderNeedsAMaterialCode(PublishedEvents events) {
        assertBadRequest(new OrderRequest("c1", null, true, null, 1));
        assertBadRequest(new OrderRequest("c1", null, true, "IRON&01", 1));
        assertBadRequest(new OrderRequest("c1", null, true, "iron-01", 1));
        assertThat(events.ofType(WorkOrderRequested.class)).isEmpty();
    }

    @Test
    void aStockOrderNeedsASku() {
        assertBadRequest(new OrderRequest("c1", null, false, null, null));
        assertBadRequest(new OrderRequest("c1", "HAMMER 01", false, null, null));
    }

    @Test
    void aValidCustomOrderWithoutQuantityStillMeansOne(Scenario scenario) {
        scenario.stimulate(() -> orders.place(new OrderRequest("c1", null, true, "IRON-01", null)))
                .andWaitForEventOfType(WorkOrderRequested.class)
                .toArriveAndVerify(e -> assertThat(e.quantity()).isEqualTo(1));
    }

    private void assertBadRequest(OrderRequest request) {
        assertThatThrownBy(() -> orders.place(request))
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
