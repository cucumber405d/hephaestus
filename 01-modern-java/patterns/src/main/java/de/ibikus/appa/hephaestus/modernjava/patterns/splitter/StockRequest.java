package de.ibikus.appa.hephaestus.modernjava.patterns.splitter;

/** One line of an order on its own way to the stock: the order number and the part bring the answer back home. */
public record StockRequest(String orderId, int part, String product, int quantity) {}
