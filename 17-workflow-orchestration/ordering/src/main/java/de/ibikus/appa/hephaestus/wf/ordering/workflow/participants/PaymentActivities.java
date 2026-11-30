package de.ibikus.appa.hephaestus.wf.ordering.workflow.participants;

import io.temporal.activity.ActivityInterface;

/**
 * Copy of the participant's contract (no shared libraries between services): names, prefix and types must match.
 * The payment step as Temporal activities on task queue "payment". The activity type names (PaymentReserve,
 * PaymentRefund) and the request type are the contract with Ordering's workflow, which keeps a copy of this interface.
 * A refusal is a non-retryable failure of type {@code PaymentDeclined}; anything else is retried by Temporal.
 */
@ActivityInterface(namePrefix = "Payment")
public interface PaymentActivities {

    String DECLINED = "PaymentDeclined";

    void reserve(PaymentRequest request);

    void refund(PaymentRequest request);
}
