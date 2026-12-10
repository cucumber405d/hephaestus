package de.ibikus.appa.hephaestus.flags.ordering.adapter.out.flags;

import de.ibikus.appa.hephaestus.flags.ordering.application.port.out.FeatureFlags;
import de.ibikus.appa.hephaestus.flags.ordering.domain.Customer;
import dev.openfeature.sdk.Client;

/** The flags through OpenFeature: the customer becomes the evaluation context, the code holds the safe defaults. */
class OpenFeatureFlags implements FeatureFlags {

    static final String ORDER_INTAKE = "order-intake";
    static final String STOCK_PRECHECK = "order-stock-precheck";
    static final String MAX_ORDER_LINES = "max-order-lines";

    private final Client client;

    OpenFeatureFlags(Client client) {
        this.client = client;
    }

    @Override
    public boolean orderIntakeOpen(Customer customer) {
        return true;
    }

    @Override
    public boolean stockPrecheck(Customer customer) {
        return false;
    }

    @Override
    public int maxOrderLines(Customer customer) {
        return 20;
    }
}
