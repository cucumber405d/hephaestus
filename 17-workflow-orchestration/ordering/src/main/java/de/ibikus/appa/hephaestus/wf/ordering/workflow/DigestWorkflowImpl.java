package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import io.temporal.activity.ActivityOptions;
import io.temporal.workflow.Workflow;
import java.time.Duration;

/** One activity: the data lives in Ordering's database, not in Temporal (no custom search attributes needed). */
public class DigestWorkflowImpl implements DigestWorkflow {

    private final OrderingActivities ordering = Workflow.newActivityStub(
            OrderingActivities.class,
            ActivityOptions.newBuilder()
                    .setTaskQueue(OrderWorkflow.TASK_QUEUE)
                    .setStartToCloseTimeout(Duration.ofSeconds(30))
                    .build());

    @Override
    public int run(Duration olderThan) {
        return ordering.digest(olderThan);
    }
}
