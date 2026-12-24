package de.ibikus.appa.hephaestus.modernjava.patterns.facade;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OrderDeskTest {

    private final Stock stock = new Stock(Map.of("sword", 1));
    private final Cashier cashier = new Cashier(Money.eur("200.00"));
    private final CourierBook couriers = new CourierBook();
    private final OrderDesk desk = new OrderDesk(stock, cashier, couriers);

    @Test
    void oneCallReservesChargesAndBooksTheCourier() {
        assertThat(desk.place("anna", "sword", Money.eur("120.50"))).isTrue();

        assertThat(stock.available("sword")).isZero();
        assertThat(cashier.charged()).containsExactly("anna: 120.50 EUR");
        assertThat(couriers.booked()).containsExactly("sword -> anna");
    }

    @Test
    void aDeclinedPaymentPutsTheItemBack() {
        assertThat(desk.place("anna", "sword", Money.eur("999.00"))).isFalse();

        assertThat(stock.available("sword")).isEqualTo(1);
        assertThat(couriers.booked()).isEmpty();
    }

    @Test
    void nothingIsChargedForAnItemThatIsNotThere() {
        assertThat(desk.place("anna", "shield", Money.eur("80.00"))).isFalse();

        assertThat(cashier.charged()).isEmpty();
    }

    @Test
    void otherPackagesSeeOnlyTheDesk() {
        var opened = OrderDesk.open(Map.of("sword", 1), Money.eur("200.00"));
        assertThat(opened.place("anna", "sword", Money.eur("120.50"))).isTrue();

        assertThat(OrderDesk.class).isPublic();
        assertThat(List.of(Stock.class, Cashier.class, CourierBook.class))
                .allSatisfy(part -> assertThat(part).isPackagePrivate());
    }
}
