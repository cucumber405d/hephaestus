package de.ibikus.appa.hephaestus.wf.ordering.workflow.participants;

/** One order line: article and quantity. */
public record Line(String sku, int quantity) {}
