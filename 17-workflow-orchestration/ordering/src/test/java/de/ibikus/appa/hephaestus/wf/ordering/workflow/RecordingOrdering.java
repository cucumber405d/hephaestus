package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Ordering's activities for workflow tests: remembers what the workflow recorded, in order. */
class RecordingOrdering implements OrderingActivities {

    final List<String> entries = new ArrayList<>();
    final List<String> statuses = new ArrayList<>();
    final List<Integer> reminders = new ArrayList<>();

    @Override
    public synchronized void record(UUID orderId, String status, String entry) {
        statuses.add(status);
        entries.add(entry);
    }

    @Override
    public synchronized void remind(UUID orderId, int number) {
        reminders.add(number);
    }

    @Override
    public int digest(Duration olderThan) {
        return 0;
    }

    synchronized List<String> entries() {
        return List.copyOf(entries);
    }

    synchronized List<Integer> reminders() {
        return List.copyOf(reminders);
    }
}
