package de.ibikus.appa.hephaestus.flags.ordering.application.fakes;

import de.ibikus.appa.hephaestus.flags.ordering.application.port.out.FeatureFlags;
import de.ibikus.appa.hephaestus.flags.ordering.domain.Customer;
import java.util.ArrayList;
import java.util.List;

/** Flags a test sets directly; remembers every customer it was asked about. */
public class FakeFeatureFlags implements FeatureFlags {

    public boolean intakeOpen = true;
    public boolean precheck;
    public int maxLines = 20;
    private final List<Customer> asked = new ArrayList<>();

    public void reset() {
        intakeOpen = true;
        precheck = false;
        maxLines = 20;
        asked.clear();
    }

    public List<Customer> asked() {
        return asked;
    }

    @Override
    public boolean orderIntakeOpen(Customer customer) {
        asked.add(customer);
        return intakeOpen;
    }

    @Override
    public boolean stockPrecheck(Customer customer) {
        asked.add(customer);
        return precheck;
    }

    @Override
    public int maxOrderLines(Customer customer) {
        asked.add(customer);
        return maxLines;
    }
}
