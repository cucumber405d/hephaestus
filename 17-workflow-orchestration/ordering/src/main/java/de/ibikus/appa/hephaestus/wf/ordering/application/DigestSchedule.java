package de.ibikus.appa.hephaestus.wf.ordering.application;

/** The daily digest's schedule in Temporal. */
public interface DigestSchedule {

    /** Creates the schedule unless it exists; safe to call on every start. Returns true if it was created now. */
    boolean ensure();

    /** Runs the digest now, outside the calendar (e2e, operators). */
    void trigger();
}
