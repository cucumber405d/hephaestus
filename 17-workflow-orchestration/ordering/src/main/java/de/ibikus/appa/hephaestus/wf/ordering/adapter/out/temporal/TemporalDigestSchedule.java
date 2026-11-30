package de.ibikus.appa.hephaestus.wf.ordering.adapter.out.temporal;

import de.ibikus.appa.hephaestus.wf.ordering.application.DigestSchedule;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.DigestWorkflow;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.OrderWorkflow;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowOptions;
import io.temporal.client.schedules.Schedule;
import io.temporal.client.schedules.ScheduleActionStartWorkflow;
import io.temporal.client.schedules.ScheduleAlreadyRunningException;
import io.temporal.client.schedules.ScheduleClient;
import io.temporal.client.schedules.ScheduleClientOptions;
import io.temporal.client.schedules.ScheduleOptions;
import io.temporal.client.schedules.ScheduleSpec;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Schedule {@code orders-digest}: every day at 06:00 UTC the {@link DigestWorkflow} runs. Ordering creates it at
 * startup; a second replica or a restart finds it existing — that is the expected case, not an error. Temporal being
 * down at startup is logged, not fatal: the next start or a trigger creates it.
 */
@Component
class TemporalDigestSchedule implements DigestSchedule {

    static final String CRON = "0 6 * * *";
    private static final Logger LOG = LoggerFactory.getLogger(TemporalDigestSchedule.class);

    private final ScheduleClient schedules;
    private final Duration olderThan;
    private final boolean createAtStartup;

    TemporalDigestSchedule(
            WorkflowClient client,
            @Value("${orders.digest.older-than:3d}") Duration olderThan,
            @Value("${orders.digest.schedule-at-startup:true}") boolean createAtStartup) {
        this.schedules = ScheduleClient.newInstance(
                client.getWorkflowServiceStubs(),
                ScheduleClientOptions.newBuilder()
                        .setNamespace(client.getOptions().getNamespace())
                        .build());
        this.olderThan = olderThan;
        this.createAtStartup = createAtStartup;
    }

    @EventListener(ApplicationReadyEvent.class)
    void atStartup() {
        if (!createAtStartup) {
            return;
        }
        try {
            ensure();
        } catch (RuntimeException e) {
            LOG.warn("Schedule {} not created at startup: {}", DigestWorkflow.SCHEDULE_ID, e.getMessage());
        }
    }

    @Override
    public boolean ensure() {
        var action = ScheduleActionStartWorkflow.newBuilder()
                .setWorkflowType(DigestWorkflow.class)
                .setArguments(olderThan)
                .setOptions(WorkflowOptions.newBuilder()
                        .setWorkflowId(DigestWorkflow.SCHEDULE_ID + "-run")
                        .setTaskQueue(OrderWorkflow.TASK_QUEUE)
                        .build())
                .build();
        var schedule = Schedule.newBuilder()
                .setAction(action)
                .setSpec(ScheduleSpec.newBuilder()
                        .setCronExpressions(List.of(CRON))
                        .build())
                .build();
        try {
            schedules.createSchedule(
                    DigestWorkflow.SCHEDULE_ID,
                    schedule,
                    ScheduleOptions.newBuilder().build());
            LOG.info("Schedule {} created ({} UTC)", DigestWorkflow.SCHEDULE_ID, CRON);
            return true;
        } catch (ScheduleAlreadyRunningException exists) {
            return false;
        }
    }

    @Override
    public void trigger() {
        ensure();
        schedules.getHandle(DigestWorkflow.SCHEDULE_ID).trigger();
    }
}
