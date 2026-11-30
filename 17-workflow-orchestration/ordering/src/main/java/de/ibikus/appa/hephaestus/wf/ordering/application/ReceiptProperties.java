package de.ibikus.appa.hephaestus.wf.ordering.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** How long the workflow waits for the receipt before the reminder and before closing the order. */
@ConfigurationProperties("orders.receipt")
public record ReceiptProperties(Duration reminderAfter, Duration autoCloseAfter) {}
