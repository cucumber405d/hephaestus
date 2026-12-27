package de.ibikus.appa.hephaestus.modernjava.patterns.pages;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** {@code /orders} */
public final class OrderListPage implements PageController {

    private static final Template PAGE = Template.file("orders.html");
    private static final Template ROW = Template.file("order-row.html");

    private final List<Order> orders;

    public OrderListPage(List<Order> orders) {
        this.orders = orders;
    }

    @Override
    public Optional<Html> show(String rest) {
        if (!rest.isEmpty()) {
            return Optional.empty();
        }
        var rows = orders.stream()
                .map(order -> ROW.fill(Map.of("id", order.id(), "product", order.product())))
                .map(Html::markup)
                .collect(Collectors.joining());
        return Optional.of(PAGE.fill(Map.of("count", orders.size(), "rows", new Html(rows))));
    }
}
