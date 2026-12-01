package de.ibikus.appa.hephaestus.wf.payment.adapter.in.temporal;

import de.ibikus.appa.hephaestus.wf.payment.adapter.in.admin.Levers;
import de.ibikus.appa.hephaestus.wf.payment.api.PaymentActivities;
import de.ibikus.appa.hephaestus.wf.payment.api.PaymentRequest;
import de.ibikus.appa.hephaestus.wf.payment.application.PaymentService;
import de.ibikus.appa.hephaestus.wf.payment.domain.Outcome;
import io.temporal.failure.ApplicationFailure;
import org.springframework.stereotype.Component;

/**
 * The worker side of the payment step. A refusal becomes a non-retryable {@link ApplicationFailure}: retrying cannot
 * change a credit limit. Any other exception is a technical failure that Temporal retries by the workflow's policy.
 * A reservation blocked by an earlier refund (the workflow already compensated) returns quietly.
 */
@Component("paymentActivities")
class PaymentActivitiesImpl implements PaymentActivities {

    private final PaymentService payments;
    private final Levers levers;

    PaymentActivitiesImpl(PaymentService payments, Levers levers) {
        this.payments = payments;
        this.levers = levers;
    }

    @Override
    public void reserve(PaymentRequest request) {
        levers.enter();
        if (levers.failsFor(request.customerId())) {
            throw ApplicationFailure.newNonRetryableFailure("payment provider refused (injected)", DECLINED);
        }
        var outcome = payments.reserve(request.orderId(), request.customerId(), request.amount());
        if (outcome == Outcome.DECLINED) {
            throw ApplicationFailure.newNonRetryableFailure("credit limit exceeded", DECLINED);
        }
    }

    @Override
    public void refund(PaymentRequest request) {
        levers.enter();
        payments.refund(request.orderId(), request.customerId());
    }
}
