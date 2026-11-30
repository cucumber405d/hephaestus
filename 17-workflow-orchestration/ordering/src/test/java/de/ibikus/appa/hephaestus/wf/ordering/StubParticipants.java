package de.ibikus.appa.hephaestus.wf.ordering;

import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.DeliveryActivities;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.DeliveryRequest;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.InventoryActivities;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.PaymentActivities;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.PaymentRequest;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.StockRequest;
import io.temporal.client.WorkflowClient;
import io.temporal.worker.WorkerFactory;

/**
 * Participant workers that always say yes, on the participants' task queues and under their activity names
 * ({@code namePrefix}). If the copied contracts drifted from the participants, these would not match the names the
 * workflow schedules — that is what a real server proves and the in-memory one does not.
 */
public final class StubParticipants implements AutoCloseable {

    private final WorkerFactory factory;

    private StubParticipants(WorkerFactory factory) {
        this.factory = factory;
    }

    public static StubParticipants start(WorkflowClient client) {
        var factory = WorkerFactory.newInstance(client);
        factory.newWorker("payment").registerActivitiesImplementations(new Payment());
        factory.newWorker("inventory").registerActivitiesImplementations(new Inventory());
        factory.newWorker("delivery").registerActivitiesImplementations(new Delivery());
        factory.start();
        return new StubParticipants(factory);
    }

    @Override
    public void close() {
        factory.shutdownNow();
    }

    static final class Payment implements PaymentActivities {
        @Override
        public void reserve(PaymentRequest request) {}

        @Override
        public void refund(PaymentRequest request) {}
    }

    static final class Inventory implements InventoryActivities {
        @Override
        public void reserve(StockRequest request) {}

        @Override
        public void release(StockRequest request) {}
    }

    static final class Delivery implements DeliveryActivities {
        @Override
        public void schedule(DeliveryRequest request) {}

        @Override
        public void cancel(DeliveryRequest request) {}
    }
}
