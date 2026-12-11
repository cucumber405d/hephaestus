package de.ibikus.appa.hephaestus.flags.ordering.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.flags.ordering.application.fakes.FakeFeatureFlags;
import de.ibikus.appa.hephaestus.flags.ordering.application.fakes.FakeInventory;
import de.ibikus.appa.hephaestus.flags.ordering.application.fakes.InMemoryOrderRepository;
import de.ibikus.appa.hephaestus.flags.ordering.domain.Customer;
import de.ibikus.appa.hephaestus.flags.ordering.domain.IntakePausedException;
import de.ibikus.appa.hephaestus.flags.ordering.domain.InvalidValueException;
import de.ibikus.appa.hephaestus.flags.ordering.domain.Order;
import de.ibikus.appa.hephaestus.flags.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.flags.ordering.domain.StockShortageException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The three flags as Ordering sees them: intake switch, stock precheck, lines limit. */
class OrderServiceFlagsTest {

    private final FakeInventory inventory = new FakeInventory();
    private final InMemoryOrderRepository orders = new InMemoryOrderRepository();
    private final FakeFeatureFlags flags = new FakeFeatureFlags();
    private final OrderService service = new OrderService(
            inventory, orders, flags, Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC));
    private final Customer alice = Customer.of("c-1", "retail");

    @Test
    void intakeClosedRefusesBeforeAnything() {
        flags.intakeOpen = false;

        assertThatThrownBy(() -> place(alice, List.of(new OrderLine("ANVIL-01", 1))))
                .isInstanceOf(IntakePausedException.class);
        assertThat(inventory.reservations()).isEmpty();
        assertThat(inventory.availableCalls()).isEmpty();
        assertThat(orders.size()).isZero();
    }

    @Test
    void precheckReportsEveryShortSku() {
        flags.precheck = true;
        inventory.stock("TONGS-01", 0);
        inventory.stock("HAMMER-01", 5);
        inventory.stock("ANVIL-01", 0);

        assertThatThrownBy(() -> place(
                        alice,
                        List.of(
                                new OrderLine("TONGS-01", 1),
                                new OrderLine("HAMMER-01", 2),
                                new OrderLine("ANVIL-01", 1))))
                .isInstanceOfSatisfying(
                        StockShortageException.class,
                        e -> assertThat(e.skus()).containsExactly("ANVIL-01", "TONGS-01"));
        assertThat(inventory.reservations()).isEmpty();
    }

    @Test
    void precheckPassingReserves() {
        flags.precheck = true;

        place(alice, List.of(new OrderLine("ANVIL-01", 1), new OrderLine("HAMMER-01", 2)));

        assertThat(inventory.availableCalls()).containsExactly("ANVIL-01", "HAMMER-01");
        assertThat(inventory.reservations()).hasSize(1);
    }

    @Test
    void precheckOffKeepsTheOldPath() {
        place(alice, List.of(new OrderLine("ANVIL-01", 1)));

        assertThat(inventory.availableCalls()).isEmpty();
        assertThat(inventory.reservations()).hasSize(1);
    }

    @Test
    void linesLimitFollowsTheFlag() {
        var lines = IntStream.rangeClosed(1, 21)
                .mapToObj(i -> new OrderLine("SKU-%02d".formatted(i), 1))
                .toList();

        assertThatThrownBy(() -> place(alice, lines))
                .isInstanceOf(InvalidValueException.class)
                .hasMessageContaining("1..20");
        flags.maxLines = 50;
        assertThat(place(alice, lines).lines()).hasSize(21);
    }

    @Test
    void theFlagsSeeTheCustomer() {
        var wholesale = Customer.of("c-7", "wholesale");

        place(wholesale, List.of(new OrderLine("ANVIL-01", 1)));

        assertThat(flags.asked()).isNotEmpty().allMatch(wholesale::equals);
    }

    @Test
    void missingCustomerIsAnonymous() {
        assertThat(Customer.of(null, " ")).isEqualTo(new Customer("anonymous", "retail"));
        assertThat(Customer.of(" c-7 ", "wholesale")).isEqualTo(new Customer("c-7", "wholesale"));
    }

    private Order place(Customer customer, List<OrderLine> lines) {
        return service.place(customer, lines, Optional.empty());
    }
}
