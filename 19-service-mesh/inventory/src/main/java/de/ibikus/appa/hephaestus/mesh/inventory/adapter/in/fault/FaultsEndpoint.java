package de.ibikus.appa.hephaestus.mesh.inventory.adapter.in.fault;

import org.springframework.boot.actuate.endpoint.InvalidEndpointRequestException;
import org.springframework.boot.actuate.endpoint.annotation.DeleteOperation;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.WriteOperation;
import org.springframework.boot.actuate.endpoint.web.annotation.WebEndpoint;

/**
 * {@code /actuator/faults} on the management port: GET shows, POST {@code {"errorRate":0.3,"delayMs":0}} sets, DELETE
 * resets. In Kubernetes only the {@code drill} service account may reach this port (L4 policy).
 */
@WebEndpoint(id = "faults")
class FaultsEndpoint {

    private final Faults faults;

    FaultsEndpoint(Faults faults) {
        this.faults = faults;
    }

    @ReadOperation
    FaultSettings read() {
        return faults.settings();
    }

    @WriteOperation
    FaultSettings write(double errorRate, long delayMs) {
        try {
            faults.set(new FaultSettings(errorRate, delayMs));
        } catch (IllegalArgumentException e) {
            throw new InvalidEndpointRequestException(e.getMessage(), e.getMessage());
        }
        return faults.settings();
    }

    @DeleteOperation
    FaultSettings reset() {
        faults.reset();
        return faults.settings();
    }
}
