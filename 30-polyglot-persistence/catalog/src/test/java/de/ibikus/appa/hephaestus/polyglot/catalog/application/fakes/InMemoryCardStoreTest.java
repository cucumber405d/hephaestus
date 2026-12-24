package de.ibikus.appa.hephaestus.polyglot.catalog.application.fakes;

import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.CardStore;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.CardStoreContract;

class InMemoryCardStoreTest extends CardStoreContract {

    private final InMemoryCardStore store = new InMemoryCardStore();

    @Override
    protected CardStore store() {
        return store;
    }

    @Override
    protected void deleteEverything() {
        store.clear();
    }

    @Override
    protected AutoCloseable breakPriceHistory() {
        store.breakHistory(true);
        return () -> store.breakHistory(false);
    }
}
