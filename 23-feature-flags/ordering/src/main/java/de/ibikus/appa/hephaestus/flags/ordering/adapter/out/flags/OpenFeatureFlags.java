package de.ibikus.appa.hephaestus.flags.ordering.adapter.out.flags;

import de.ibikus.appa.hephaestus.flags.ordering.application.port.out.FeatureFlags;
import de.ibikus.appa.hephaestus.flags.ordering.domain.Customer;
import dev.openfeature.sdk.Client;
import dev.openfeature.sdk.EvaluationContext;
import dev.openfeature.sdk.ImmutableContext;
import dev.openfeature.sdk.Value;
import java.util.Map;

/** The flags through OpenFeature: the customer becomes the evaluation context, the code holds the safe defaults. */
class OpenFeatureFlags implements FeatureFlags {

    static final String ORDER_INTAKE = "order-intake";
    static final String STOCK_PRECHECK = "order-stock-precheck";
    static final String MAX_ORDER_LINES = "max-order-lines";

    static final int DEFAULT_MAX_ORDER_LINES = 20;

    private final Client client;

    OpenFeatureFlags(Client client) {
        this.client = client;
    }

    /** Each default is the safe value: what a missing or broken flag source must lead to. */
    @Override
    public boolean orderIntakeOpen(Customer customer) {
        return client.getBooleanValue(ORDER_INTAKE, true, context(customer));
    }

    @Override
    public boolean stockPrecheck(Customer customer) {
        return client.getBooleanValue(STOCK_PRECHECK, false, context(customer));
    }

    @Override
    public int maxOrderLines(Customer customer) {
        return client.getIntegerValue(MAX_ORDER_LINES, DEFAULT_MAX_ORDER_LINES, context(customer));
    }

    /** Passed explicitly per call (no thread-bound transaction context): plain with virtual threads and the port. */
    static EvaluationContext context(Customer customer) {
        return new ImmutableContext(customer.id(), Map.of("segment", new Value(customer.segment())));
    }
}
