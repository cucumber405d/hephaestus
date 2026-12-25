package de.ibikus.appa.hephaestus.modernjava.patterns.pipesfilters;

import java.util.function.Consumer;

/**
 * One transformation: takes a message and gives none, one or several to {@code out}. It knows neither its neighbours
 * nor the pipes.
 */
@FunctionalInterface
public interface Filter<I, O> {

    void apply(I message, Consumer<? super O> out);
}
