package de.ibikus.appa.hephaestus.modernjava.patterns.presentation;

/**
 * MVP. The presenter holds the view and tells it every single thing to show. The view decides nothing, so a test
 * replaces it with two fields; the price is a method of the interface for everything visible.
 */
public final class OrderPresenter {

    /** What the presenter needs from a view, in words of the screen and not of a toolkit. */
    public interface View {

        void showTotal(String text);

        void enableButton(boolean enabled);
    }

    private final OrderForm form;
    private final View view;

    public OrderPresenter(OrderForm form, View view) {
        this.form = form;
        this.view = view;
    }

    /** The view passes the event on and waits to be told. */
    public void quantityTyped(String quantity) {
        var total = form.total(quantity);
        view.showTotal(total.map(Object::toString).orElse(OrderForm.HINT));
        view.enableButton(total.isPresent());
    }
}
