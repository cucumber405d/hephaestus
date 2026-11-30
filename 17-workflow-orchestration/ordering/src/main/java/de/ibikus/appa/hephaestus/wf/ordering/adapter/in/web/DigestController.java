package de.ibikus.appa.hephaestus.wf.ordering.adapter.in.web;

import de.ibikus.appa.hephaestus.wf.ordering.application.DigestSchedule;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderService;
import de.ibikus.appa.hephaestus.wf.ordering.application.Orders;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** The digests written by the scheduled workflow, and a manual trigger of the schedule. */
@RestController
class DigestController {

    private final OrderService orders;
    private final DigestSchedule schedule;

    DigestController(OrderService orders, DigestSchedule schedule) {
        this.orders = orders;
        this.schedule = schedule;
    }

    @GetMapping("/admin/digests")
    List<Orders.Digest> digests() {
        return orders.digests();
    }

    @PostMapping("/admin/digests/trigger")
    ResponseEntity<Void> trigger() {
        schedule.trigger();
        return ResponseEntity.accepted().build();
    }
}
