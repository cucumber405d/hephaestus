package de.ibikus.appa.hephaestus.mesh.inventory.adapter.in.fault;

import java.util.random.RandomGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Fault injection for the drills of 19; inactive (no delay, no errors) until set through the actuator endpoint. */
@Configuration(proxyBeanMethods = false)
class FaultConfiguration {

    @Bean
    Faults faults() {
        return new Faults(RandomGenerator.getDefault());
    }

    @Bean
    FaultsEndpoint faultsEndpoint(Faults faults) {
        return new FaultsEndpoint(faults);
    }

    @Bean
    FaultInjectionFilter faultInjectionFilter(Faults faults) {
        return new FaultInjectionFilter(faults);
    }
}
