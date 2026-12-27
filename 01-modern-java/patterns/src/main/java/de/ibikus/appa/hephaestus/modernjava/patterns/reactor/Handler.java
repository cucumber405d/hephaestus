package de.ibikus.appa.hephaestus.modernjava.patterns.reactor;

import java.io.IOException;
import java.nio.channels.SelectionKey;

/** Called when its channel is ready. Reading and writing is the handler's own job, and it must never block. */
@FunctionalInterface
public interface Handler {

    void ready(SelectionKey key) throws IOException;
}
