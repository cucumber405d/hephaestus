package de.ibikus.appa.hephaestus.modernjava.patterns.leaderelection;

import java.util.Optional;

/** Where all candidates look: a row in a database, a Lease object in Kubernetes, or the memory of a test. */
public interface LeaseStore {

    Optional<Lease> read();

    /** Writes only if nobody has written since {@code seen} was read. The whole election rests on this one promise. */
    boolean replace(Optional<Lease> seen, Lease next);
}
