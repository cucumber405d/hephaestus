package de.ibikus.appa.hephaestus.wf.delivery.adapter.in.admin;

import de.ibikus.appa.hephaestus.wf.delivery.application.DeliveryLedger;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Experiment controls of this service (bound to localhost in Compose): faults, counters, state for checks. */
@RestController
@RequestMapping("/admin")
class AdminController {

    private final Levers levers;
    private final DeliveryLedger ledger;

    AdminController(Levers levers, DeliveryLedger ledger) {
        this.levers = levers;
        this.ledger = ledger;
    }

    @PutMapping("/faults")
    Faults setFaults(@RequestBody Faults faults) {
        levers.faults(faults);
        return faults;
    }

    @DeleteMapping("/faults")
    ResponseEntity<Void> clearFaults() {
        levers.faults(Faults.NONE);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/stats")
    Map<String, Long> stats() {
        return Map.of("calls", levers.calls());
    }

    @GetMapping("/deliveries/{orderId}")
    Map<String, String> delivery(@PathVariable UUID orderId) {
        return Map.of("status", ledger.status(orderId).orElse("NONE"));
    }
}
