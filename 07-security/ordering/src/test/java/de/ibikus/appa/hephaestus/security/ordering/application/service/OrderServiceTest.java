package de.ibikus.appa.hephaestus.security.ordering.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.security.ordering.application.fakes.FakeInventory;
import de.ibikus.appa.hephaestus.security.ordering.application.fakes.InMemoryOrderRepository;
import de.ibikus.appa.hephaestus.security.ordering.domain.AuditEntry;
import de.ibikus.appa.hephaestus.security.ordering.domain.AuditEntry.Action;
import de.ibikus.appa.hephaestus.security.ordering.domain.InsufficientStockException;
import de.ibikus.appa.hephaestus.security.ordering.domain.InvalidValueException;
import de.ibikus.appa.hephaestus.security.ordering.domain.InventoryUnavailableException;
import de.ibikus.appa.hephaestus.security.ordering.domain.Order;
import de.ibikus.appa.hephaestus.security.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.security.ordering.domain.OrderNotFoundException;
import de.ibikus.appa.hephaestus.security.ordering.domain.OrderStatus;
import de.ibikus.appa.hephaestus.security.ordering.domain.Requester;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderServiceTest {

    private static final String ALICE = "alice-sub";

    private final FakeInventory inventory = new FakeInventory();
    private final InMemoryOrderRepository orders = new InMemoryOrderRepository();
    private final OrderService service = new OrderService(
            inventory, orders, orders, Clock.fixed(Instant.parse("2026-11-17T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void placedOrderIsConfirmedWithItsReservation() {
        var order = service.place(ALICE, List.of(new OrderLine("ANVIL-01", 2)));

        assertThat(order.status()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(order.customerId()).isEqualTo(ALICE);
        assertThat(order.reservationId()).isNotNull();
        assertThat(orders.findById(order.id())).contains(order);
    }

    @Test
    void onlyForeignReadsAreRecorded() {
        var id = service.place(ALICE, List.of(new OrderLine("ANVIL-01", 1))).id();

        service.get(id, new Requester(ALICE, false));
        service.get(id, new Requester("admin-sub", true));

        assertThat(orders.audit()).containsExactly(ALICE + " ORDER_PLACED", "admin-sub FOREIGN_ORDER_READ");
    }

    @Test
    void duplicateSkusAreMergedBeforeReserving() {
        var order = service.place(ALICE, List.of(new OrderLine("ANVIL-01", 2), new OrderLine("ANVIL-01", 3)));

        assertThat(order.lines()).containsExactly(new OrderLine("ANVIL-01", 5));
        assertThat(inventory.reservations()).containsExactly(List.of(new OrderLine("ANVIL-01", 5)));
    }

    @Test
    void noOrderWhenStockIsShort() {
        inventory.failWith(new InsufficientStockException("TONGS-01"));

        assertThatThrownBy(() -> service.place(ALICE, List.of(new OrderLine("TONGS-01", 1))))
                .isInstanceOf(InsufficientStockException.class);
        assertThat(orders.size()).isZero();
    }

    @Test
    void noOrderWhenInventoryIsUnavailable() {
        inventory.failWith(new InventoryUnavailableException("down", null));

        assertThatThrownBy(() -> service.place(ALICE, List.of(new OrderLine("ANVIL-01", 1))))
                .isInstanceOf(InventoryUnavailableException.class);
        assertThat(orders.size()).isZero();
    }

    @Test
    void ownerReadsOwnOrder() {
        var order = service.place(ALICE, List.of(new OrderLine("ANVIL-01", 1)));

        assertThat(service.get(order.id(), new Requester(ALICE, false))).isEqualTo(order);
    }

    @Test
    void foreignOrderLooksExactlyLikeAMissingOne() {
        var order = service.place(ALICE, List.of(new OrderLine("ANVIL-01", 1)));

        assertThatThrownBy(() -> service.get(order.id(), new Requester("carol-sub", false)))
                .isInstanceOf(OrderNotFoundException.class)
                .hasMessage("Order " + order.id() + " not found");
    }

    @Test
    void adminReadsAnyOrder() {
        var order = service.place(ALICE, List.of(new OrderLine("ANVIL-01", 1)));

        assertThat(service.get(order.id(), new Requester("admin-sub", true))).isEqualTo(order);
    }

    @Test
    void blankCustomerIsRejectedBeforeReserving() {
        assertThatThrownBy(() -> service.place(" ", List.of(new OrderLine("ANVIL-01", 1))))
                .isInstanceOf(InvalidValueException.class);
        assertThat(inventory.reservations()).isEmpty();
    }

    @Test
    void emptyOrderIsInvalid() {
        assertThatThrownBy(() -> service.place(ALICE, List.of())).isInstanceOf(InvalidValueException.class);
    }

    // Idempotency-Key: a client retries after a timeout or a 503 (global review, item 6)

    @Test
    void aRepeatWithTheSameKeyReturnsTheSameOrder() {
        var lines = List.of(new OrderLine("ANVIL-01", 2));

        var first = service.place(ALICE, lines, Optional.of("key-1"));
        var second = service.place(ALICE, lines, Optional.of("key-1"));

        assertThat(second).isEqualTo(first);
        assertThat(orders.size()).isEqualTo(1);
    }

    @Test
    void aStoredRepeatDoesNotAskInventoryAgain() {
        var lines = List.of(new OrderLine("ANVIL-01", 2));
        var first = service.place(ALICE, lines, Optional.of("key-1"));
        inventory.failWith(new InventoryUnavailableException("down", null));

        assertThat(service.place(ALICE, lines, Optional.of("key-1"))).isEqualTo(first);
    }

    @Test
    void aRepeatAfterAFailedSaveReservesUnderTheSameOrderId() {
        var lines = List.of(new OrderLine("ANVIL-01", 2));
        orders.failNextInsert();
        assertThatThrownBy(() -> service.place(ALICE, lines, Optional.of("key-1")))
                .isInstanceOf(IllegalStateException.class);

        var order = service.place(ALICE, lines, Optional.of("key-1"));

        // Inventory is idempotent per order id: the second reserve returns the first reservation, none is orphaned
        assertThat(inventory.reservedOrderIds()).containsExactly(order.id(), order.id());
    }

    @Test
    void aConcurrentRepeatGetsTheOrderStoredFirst() {
        var stored = UUID.randomUUID();
        orders.raceNextInsert(order ->
                new Order(order.id(), order.customerId(), order.status(), order.lines(), stored, order.createdAt()));

        var order = service.place(ALICE, List.of(new OrderLine("ANVIL-01", 2)), Optional.of("key-1"));

        assertThat(order.reservationId()).isEqualTo(stored);
    }

    @Test
    void theSameKeyWithOtherLinesIsAnotherOrder() {
        var first = service.place(ALICE, List.of(new OrderLine("ANVIL-01", 2)), Optional.of("key-1"));
        var second = service.place(ALICE, List.of(new OrderLine("ANVIL-01", 3)), Optional.of("key-1"));

        assertThat(second.id()).isNotEqualTo(first.id());
    }

    @Test
    void withoutAKeyEveryRequestIsANewOrder() {
        var lines = List.of(new OrderLine("ANVIL-01", 2));

        var first = service.place(ALICE, lines);
        var second = service.place(ALICE, lines);

        assertThat(second.id()).isNotEqualTo(first.id());
        assertThat(orders.size()).isEqualTo(2);
    }

    @Test
    void theSameKeyFromAnotherCustomerIsAnotherOrder() {
        var lines = List.of(new OrderLine("ANVIL-01", 2));

        var alices = service.place(ALICE, lines, Optional.of("key-1"));
        var bobs = service.place("bob-sub", lines, Optional.of("key-1"));

        assertThat(bobs.id()).isNotEqualTo(alices.id());
        assertThat(bobs.customerId()).isEqualTo("bob-sub");
    }

    /** The order id is a hash (MD5) of customer, key and lines: whoever finds a second preimage still gets nothing. */
    @Test
    void aRepeatNeverReturnsTheOrderOfAnotherCustomer() {
        var lines = List.of(new OrderLine("ANVIL-01", 2));
        var bobs = orderOfBob(OrderService.orderIdFor(ALICE, "key-1", lines));
        orders.insertOrGet(bobs, new AuditEntry(bobs.createdAt(), "bob-sub", Action.ORDER_PLACED, bobs.id()));

        assertThatThrownBy(() -> service.place(ALICE, lines, Optional.of("key-1")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("bob");
        assertThat(inventory.reservations()).isEmpty();
    }

    @Test
    void aConcurrentRepeatNeverReturnsTheOrderOfAnotherCustomer() {
        orders.raceNextInsert(order -> orderOfBob(order.id()));

        assertThatThrownBy(() -> service.place(ALICE, List.of(new OrderLine("ANVIL-01", 2)), Optional.of("key-1")))
                .isInstanceOf(IllegalStateException.class);
    }

    private static Order orderOfBob(UUID id) {
        return new Order(
                id,
                "bob-sub",
                OrderStatus.CONFIRMED,
                List.of(new OrderLine("ANVIL-01", 2)),
                UUID.randomUUID(),
                Instant.parse("2026-11-17T09:00:00Z"));
    }
}
