package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import io.temporal.workflow.WorkflowInterface;
import io.temporal.workflow.WorkflowMethod;
import java.time.Duration;

/** The daily digest, started by the Temporal Schedule {@value #SCHEDULE_ID} on task queue "ordering". */
@WorkflowInterface
public interface DigestWorkflow {

    String SCHEDULE_ID = "orders-digest";

    /** Counts orders waiting for the receipt longer than {@code olderThan}; the activity stores the digest row. */
    @WorkflowMethod
    int run(Duration olderThan);
}
