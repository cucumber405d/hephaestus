package de.ibikus.appa.hephaestus.wf.ordering.workflow;

/** How the workflow ended: final status and, for REJECTED/CANCELLED, why. */
public record OrderOutcome(String status, String reason) {}
