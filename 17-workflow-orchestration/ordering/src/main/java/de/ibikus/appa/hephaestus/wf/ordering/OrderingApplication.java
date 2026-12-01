package de.ibikus.appa.hephaestus.wf.ordering;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Orders: the REST API, the order workflow (the saga of 10 on Temporal) and its activities. */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class OrderingApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrderingApplication.class, args);
    }
}
