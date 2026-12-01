package de.ibikus.appa.hephaestus.wf.ordering.adapter.in.temporal;

import de.ibikus.appa.hephaestus.wf.ordering.application.OrderService;
import de.ibikus.appa.hephaestus.wf.ordering.domain.Status;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.OrderingActivities;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** The workflow's writes into Ordering's database, as activities on task queue "ordering" (retried if they fail). */
@Component("orderingActivities")
class OrderingActivitiesImpl implements OrderingActivities {

    private static final Logger LOG = LoggerFactory.getLogger(OrderingActivitiesImpl.class);

    private final OrderService orders;

    OrderingActivitiesImpl(OrderService orders) {
        this.orders = orders;
    }

    @Override
    public void record(UUID orderId, String status, String entry) {
        orders.record(orderId, Status.valueOf(status), entry);
    }

    @Override
    public void remind(UUID orderId, int number) {
        LOG.info("Reminder {} to confirm the receipt of order {}", number, orderId);
        orders.note(orderId, "reminder " + number + " sent");
    }

    @Override
    public int digest(Duration olderThan) {
        return orders.digest(olderThan);
    }
}
