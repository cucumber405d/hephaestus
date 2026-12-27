package de.ibikus.appa.hephaestus.modernjava.patterns.pages;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** {@code /orders/7} */
public final class OrderPage implements PageController {

    private static final Template PAGE = Template.file("order.html");

    private final List<Order> orders;

    public OrderPage(List<Order> orders) {
        this.orders = orders;
    }

    @Override
    public Optional<Html> show(String rest) {
        return orders.stream()
                .filter(order -> order.id().equals(rest))
                .findFirst()
                .map(order ->
                        PAGE.fill(Map.of("id", order.id(), "customer", order.customer(), "product", order.product())));
    }
}
