package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import java.time.Instant;

/** The workflow's answer to the query "live": status, current step, the deadline it waits for, reminders sent. */
public record OrderSnapshot(String status, String step, Instant waitingUntil, int reminders) {}
