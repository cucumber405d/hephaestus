package de.ibikus.appa.hephaestus.modernjava.patterns.presentation;

/**
 * MVVM: a presentation model made of properties. It does not know the view either, but its changes reach the view by
 * themselves, because the view has bound its fields to them.
 */
public final class OrderViewModel {

    private final Property<String> quantity = new Property<>("");
    private final Property<String> total = new Property<>(OrderForm.HINT);
    private final Property<Boolean> canOrder = new Property<>(false);

    public OrderViewModel(OrderForm form) {
        quantity.onChange(text -> {
            var money = form.total(text);
            total.set(money.map(Object::toString).orElse(OrderForm.HINT));
            canOrder.set(money.isPresent());
        });
    }

    public void clear() {
        quantity.set("");
    }

    public Property<String> quantity() {
        return quantity;
    }

    public Property<String> total() {
        return total;
    }

    public Property<Boolean> canOrder() {
        return canOrder;
    }
}
