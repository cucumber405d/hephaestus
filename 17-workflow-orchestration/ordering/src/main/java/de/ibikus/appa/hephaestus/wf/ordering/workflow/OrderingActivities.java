package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import io.temporal.activity.ActivityInterface;
import java.time.Duration;
import java.util.UUID;

/** Ordering's own activities on task queue "ordering": what the workflow writes into the order's database. */
@ActivityInterface(namePrefix = "Ordering")
public interface OrderingActivities {

    /** Appends a history entry and moves the order to {@code status}. */
    void record(UUID orderId, String status, String entry);

    /** Reminds the customer to confirm the receipt (here: a history entry and a log line). */
    void remind(UUID orderId, int number);

    /** Counts orders waiting for the receipt longer than {@code olderThan} and stores the digest; returns the count. */
    int digest(Duration olderThan);
}
