package de.ibikus.appa.hephaestus.modernjava.patterns.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * One form, three patterns: a quantity field, a total, a button. The rules are the same every time; the difference is
 * who brings a change to the view. The three views below have no toolkit, so that this one step is easy to see.
 */
class OrderFormTest {

    private final OrderForm form = new OrderForm(Money.eur("120.50"));

    /** MVP: the view can only be told what to show. */
    private static final class PassiveView implements OrderPresenter.View {
        private String total = "";
        private boolean buttonEnabled;

        @Override
        public void showTotal(String text) {
            total = text;
        }

        @Override
        public void enableButton(boolean enabled) {
            buttonEnabled = enabled;
        }
    }

    /** Presentation model: the view knows the model and fetches the new state itself. */
    private static final class FetchingView {
        private final OrderScreen screen;
        private String total = "";
        private boolean buttonEnabled;

        private FetchingView(OrderScreen screen) {
            this.screen = screen;
        }

        private void refresh() {
            total = screen.total();
            buttonEnabled = screen.canOrder();
        }
    }

    /** MVVM: the view says once what belongs together; no line of it copies a value. */
    private static final class BoundView {
        private final Property<String> field = new Property<>("");
        private final Property<String> total = new Property<>("");
        private final Property<Boolean> buttonEnabled = new Property<>(false);

        private BoundView(OrderViewModel model) {
            field.bindBothWays(model.quantity());
            total.bindTo(model.total());
            buttonEnabled.bindTo(model.canOrder());
        }
    }

    @Test
    void mvpThePresenterUpdatesTheView() {
        var view = new PassiveView();
        var presenter = new OrderPresenter(form, view);

        presenter.quantityTyped("2");
        assertThat(view.total).isEqualTo("241.00 EUR");
        assertThat(view.buttonEnabled).isTrue();

        presenter.quantityTyped("two");
        assertThat(view.total).isEqualTo("Please enter a number from 1 to 99");
        assertThat(view.buttonEnabled).isFalse();
    }

    @Test
    void presentationModelTheViewFetchesTheState() {
        var screen = new OrderScreen(form);
        var view = new FetchingView(screen);

        screen.quantityTyped("2");
        assertThat(view.total).as("nobody told the view").isEmpty();

        view.refresh();
        assertThat(view.total).isEqualTo("241.00 EUR");
        assertThat(view.buttonEnabled).isTrue();

        screen.quantityTyped("0");
        view.refresh();
        assertThat(view.total).isEqualTo("Please enter a number from 1 to 99");
        assertThat(view.buttonEnabled).isFalse();
    }

    @Test
    void mvvmTheBindingUpdatesTheView() {
        var model = new OrderViewModel(form);
        var view = new BoundView(model);

        view.field.set("2"); // the user types
        assertThat(view.total.get()).isEqualTo("241.00 EUR");
        assertThat(view.buttonEnabled.get()).isTrue();

        model.clear(); // the program changes the same field
        assertThat(view.field.get()).isEmpty();
        assertThat(view.buttonEnabled.get()).isFalse();
    }

    @Test
    void aViewBoundLaterShowsTheCurrentState() {
        var model = new OrderViewModel(form);
        model.quantity().set("3");

        var view = new BoundView(model);

        assertThat(view.field.get()).isEqualTo("3");
        assertThat(view.total.get()).isEqualTo("361.50 EUR");
    }

    @Test
    void theRulesOfTheFormDoNotKnowAnyView() {
        assertThat(form.total("99")).contains(Money.eur("11929.50"));
        for (var wrong : List.of("", "0", "100", "-1", "1.5", "a")) {
            assertThat(form.total(wrong)).isEmpty();
        }
    }

    @Test
    void anUnchangedValueIsNotAnnounced() {
        var property = new Property<>("a");
        var seen = new ArrayList<String>();
        property.onChange(seen::add);

        property.set("a");
        property.set("b");

        assertThat(seen).containsExactly("b");
        assertThatThrownBy(() -> property.set(null)).isInstanceOf(NullPointerException.class);
    }
}
