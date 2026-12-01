package de.ibikus.appa.hephaestus.wf.inventory.api;

/** One order line: article and quantity. */
public record Line(String sku, int quantity) {}
