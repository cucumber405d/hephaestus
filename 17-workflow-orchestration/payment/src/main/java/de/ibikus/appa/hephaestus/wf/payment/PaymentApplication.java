package de.ibikus.appa.hephaestus.wf.payment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Saga participant as a Temporal worker: reserves the order amount against the customer's credit limit, refunds it. */
@SpringBootApplication
public class PaymentApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentApplication.class, args);
    }
}
