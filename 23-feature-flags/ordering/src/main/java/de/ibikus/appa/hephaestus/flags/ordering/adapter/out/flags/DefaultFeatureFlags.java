package de.ibikus.appa.hephaestus.flags.ordering.adapter.out.flags;

import de.ibikus.appa.hephaestus.flags.ordering.application.port.out.FeatureFlags;
import de.ibikus.appa.hephaestus.flags.ordering.domain.Customer;
import org.springframework.stereotype.Component;

/** The code defaults until the OpenFeature adapter exists: intake open, no precheck, 20 lines. */
@Component
class DefaultFeatureFlags implements FeatureFlags {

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
