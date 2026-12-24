package de.ibikus.appa.hephaestus.modernjava.patterns.servicelocator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The same desk twice. The difference shows when somebody forgets the courier. */
class OrderDeskTest {

    private final List<String> reserved = new ArrayList<>();
    private final List<String> booked = new ArrayList<>();

    private final Stock stock = product -> product.equals("sword") && reserved.add(product);
    private final Courier courier = booked::add;

    /** The registry is global: without this line one test would see the services of another. */
    @AfterEach
    void emptyTheRegistry() {
        Services.clear();
    }

    @Test
    void bothDesksPlaceAnOrder() {
        Services.register(Stock.class, stock);
        Services.register(Courier.class, courier);

        assertThat(new LocatingOrderDesk().place("sword")).isTrue();
        assertThat(new InjectedOrderDesk(stock, courier).place("sword")).isTrue();

        assertThat(booked).containsExactly("sword", "sword");
        assertThat(new InjectedOrderDesk(stock, courier).place("shield")).isFalse();
    }

    @Test
    void anEmptiedRegistryKnowsNobody() {
        Services.register(Stock.class, stock);
        Services.clear();

        assertThatThrownBy(() -> Services.find(Stock.class)).isInstanceOf(IllegalStateException.class);
    }

    /** The signature promises that the desk needs nothing, and creating it works. */
    @Test
    void theLocatingDeskHidesWhatItNeeds() {
        assertThat(LocatingOrderDesk.class.getConstructors())
                .singleElement()
                .satisfies(constructor ->
                        assertThat(constructor.getParameterTypes()).isEmpty());
        assertThat(InjectedOrderDesk.class.getConstructors())
                .singleElement()
                .satisfies(constructor ->
                        assertThat(constructor.getParameterTypes()).containsExactly(Stock.class, Courier.class));
    }

    /** It even serves a customer; the first real order finds the gap, and by then the sword is already reserved. */
    @Test
    void aForgottenServiceIsFoundInTheMiddleOfAnOrder() {
        Services.register(Stock.class, stock);
        var desk = new LocatingOrderDesk();

        assertThat(desk.place("shield")).isFalse();
        assertThatThrownBy(() -> desk.place("sword"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Courier");

        assertThat(reserved).containsExactly("sword");
        assertThat(booked).isEmpty();
    }

    @Test
    void theInjectedDeskCannotBeCreatedWithoutTheCourier() {
        assertThatThrownBy(() -> new InjectedOrderDesk(stock, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new InjectedOrderDesk(null, courier)).isInstanceOf(NullPointerException.class);
    }
}
