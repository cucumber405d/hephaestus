package de.ibikus.appa.hephaestus.modernjava.patterns.presentation;

import static java.util.Objects.requireNonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Data binding: a value that tells its observers when it changes. JavaFX, Android and the web frameworks bring their
 * own; this is what is inside. For one thread, as user interfaces are.
 */
public final class Property<T> {

    private final List<Consumer<? super T>> observers = new ArrayList<>();
    private T value;

    public Property(T value) {
        this.value = requireNonNull(value);
    }

    public T get() {
        return value;
    }

    /** An unchanged value is not announced: this ends the circle of two properties bound both ways. */
    public void set(T newValue) {
        if (!value.equals(requireNonNull(newValue))) {
            value = newValue;
            observers.forEach(observer -> observer.accept(newValue));
        }
    }

    public void onChange(Consumer<? super T> observer) {
        observers.add(observer);
    }

    /** Takes the value of {@code source}, now and after every change. */
    public void bindTo(Property<T> source) {
        set(source.get());
        source.onChange(this::set);
    }

    /** Starts with the value of {@code other}; after that a change on either side reaches the other one. */
    public void bindBothWays(Property<T> other) {
        bindTo(other);
        onChange(other::set);
    }
}
