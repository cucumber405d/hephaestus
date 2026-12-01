package de.ibikus.appa.hephaestus.wf.inventory.domain;

/** One article and the quantity an order wants of it. */
public record Want(String sku, int quantity) {}
