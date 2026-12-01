package de.ibikus.appa.hephaestus.wf.ordering.application;

import de.ibikus.appa.hephaestus.wf.ordering.domain.Status;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Order rows, lines and history in Ordering's database. */
public interface Orders {

    /** Inserts the order; with an idempotency key already used, inserts nothing and returns the existing order. */
    Order insertOrGet(Order order, String idempotencyKey);

    Optional<Order> find(UUID id);

    /** Appends a history entry and moves the order to {@code status} (reason kept for REJECTED and CANCELLED). */
    void record(UUID id, Status status, String entry, Instant at);

    /** Marks the cancel request of a PENDING order once; false if it was already marked. */
    boolean markCancelRequested(UUID id, Instant at);

    /** Appends a history entry without a status change. */
    void note(UUID id, String entry, Instant at);

    List<HistoryEntry> historyOf(UUID id);

    /** PENDING orders created before {@code before}: candidates for a workflow that was never started. */
    List<Order> pendingCreatedBefore(Instant before);

    /** CONFIRMED orders whose confirmation is older than {@code before}. */
    int confirmedBefore(Instant before);

    void digest(Instant at, int waiting);

    List<Digest> digests();

    record Digest(Instant at, int waiting) {}
}
