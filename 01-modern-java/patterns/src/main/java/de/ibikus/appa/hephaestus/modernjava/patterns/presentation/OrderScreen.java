package de.ibikus.appa.hephaestus.modernjava.patterns.presentation;

/**
 * Presentation model. The whole state of the screen without the screen: the view reads it when it wants to. The class
 * does not know that a view exists, so forgetting to refresh is a mistake of the view.
 */
public final class OrderScreen {

    private final OrderForm form;
    private String quantity = "";

    public OrderScreen(OrderForm form) {
        this.form = form;
    }

    public void quantityTyped(String text) {
        quantity = text;
    }

    public String total() {
        return form.total(quantity).map(Object::toString).orElse(OrderForm.HINT);
    }

    public boolean canOrder() {
        return form.total(quantity).isPresent();
    }
}
