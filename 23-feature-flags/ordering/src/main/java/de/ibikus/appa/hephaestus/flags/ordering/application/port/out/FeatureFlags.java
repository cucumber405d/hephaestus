package de.ibikus.appa.hephaestus.flags.ordering.application.port.out;

import de.ibikus.appa.hephaestus.flags.ordering.domain.Customer;

/** The feature flags Ordering reads, in Ordering's words; the values depend on the customer. */
public interface FeatureFlags {

    /** Ops kill switch: false pauses order intake. */
    boolean orderIntakeOpen(Customer customer);

    /** Release toggle: check every line's stock before reserving and report all short SKUs. */
    boolean stockPrecheck(Customer customer);

    /** Lines allowed in one order for this customer, within the hard cap {@code Order.MAX_LINES}. */
    int maxOrderLines(Customer customer);
}
