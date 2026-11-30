package de.ibikus.appa.hephaestus.wf.inventory.adapter.in.admin;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/** Current faults and counters of this instance. */
@Component
public class Levers {

    private volatile Faults faults = Faults.NONE;
    private final AtomicInteger transientLeft = new AtomicInteger();
    private final AtomicLong calls = new AtomicLong();

    public Faults faults() {
        return faults;
    }

    public void faults(Faults faults) {
        this.faults = faults;
        transientLeft.set(faults.transientFailures());
    }

    public boolean failsFor(String customerId) {
        return faults.failCustomers().contains(customerId);
    }

    /** Counts the call, waits the configured delay, then fails while injected technical failures are left. */
    public void enter() {
        calls.incrementAndGet();
        if (faults.delayMs() > 0) {
            try {
                Thread.sleep(faults.delayMs());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (transientLeft.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
            throw new IllegalStateException("transient failure (injected)");
        }
    }

    public long calls() {
        return calls.get();
    }
}
