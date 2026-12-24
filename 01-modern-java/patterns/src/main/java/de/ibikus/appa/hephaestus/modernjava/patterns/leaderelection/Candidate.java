package de.ibikus.appa.hephaestus.modernjava.patterns.leaderelection;

import java.time.Clock;
import java.time.Duration;
import java.util.OptionalLong;

/**
 * One of several equal instances. Whoever holds the lease leads and has to renew it before it runs out. A lease says who
 * leads now; it cannot stop a former leader that slept through the end of its term. That is what the token is for.
 */
public final class Candidate {

    private final String name;
    private final LeaseStore store;
    private final Duration term;
    private final Clock clock;

    /** @param name has to be unique: two instances with one name would both believe the lease is theirs */
    public Candidate(String name, LeaseStore store, Duration term, Clock clock) {
        this.name = name;
        this.store = store;
        this.term = term;
        this.clock = clock;
    }

    // tag::lead[]
    /** Takes or renews the lease. The token goes with everything the leader does; empty means: somebody else leads. */
    public OptionalLong tryToLead() {
        var now = clock.instant();
        var seen = store.read();
        boolean running = seen.filter(lease -> now.isBefore(lease.until())).isPresent();
        boolean mine = seen.filter(lease -> lease.holder().equals(name)).isPresent();
        if (running && !mine) {
            return OptionalLong.empty();
        }
        long last = seen.map(Lease::token).orElse(0L);
        long token = running ? last : last + 1;
        return store.replace(seen, new Lease(name, now.plus(term), token))
                ? OptionalLong.of(token)
                : OptionalLong.empty();
    }
    // end::lead[]

    /** An orderly shutdown: the others need not wait for the end of the term. */
    public void resign() {
        var seen = store.read();
        seen.filter(lease -> lease.holder().equals(name))
                .ifPresent(lease -> store.replace(seen, new Lease(name, clock.instant(), lease.token())));
    }
}
