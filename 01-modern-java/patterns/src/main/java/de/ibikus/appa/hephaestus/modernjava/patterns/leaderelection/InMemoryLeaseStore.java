package de.ibikus.appa.hephaestus.modernjava.patterns.leaderelection;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/** For threads of one process. In SQL the same promise is {@code update ... where token = ? and until = ?}. */
public final class InMemoryLeaseStore implements LeaseStore {

    private final AtomicReference<Lease> lease = new AtomicReference<>();

    @Override
    public Optional<Lease> read() {
        return Optional.ofNullable(lease.get());
    }

    @Override
    public boolean replace(Optional<Lease> seen, Lease next) {
        return lease.compareAndSet(seen.orElse(null), next);
    }
}
