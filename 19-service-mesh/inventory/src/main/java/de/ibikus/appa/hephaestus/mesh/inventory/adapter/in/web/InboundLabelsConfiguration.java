package de.ibikus.appa.hephaestus.mesh.inventory.adapter.in.web;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * What the drills of 19 read from every API answer: the version of the pod ({@code X-Inventory-Version}) and how
 * many reservation requests reached it ({@code inventory_reservations_received_total}), counted before any injected
 * fault decides the answer, so retries by Resilience4j or by the mesh show up here one by one.
 */
@Configuration(proxyBeanMethods = false)
class InboundLabelsConfiguration {

    static final String VERSION_HEADER = "X-Inventory-Version";

    @Bean
    InboundLabelsFilter inboundLabelsFilter(MeterRegistry meters, @Value("${inventory.version}") String version) {
        var received = Counter.builder("inventory.reservations.received")
                .description("Reservation requests that reached this pod, retries included")
                .tag("version", version)
                .register(meters);
        return new InboundLabelsFilter(version, received);
    }

    /** Runs first among the API filters (before fault injection). */
    static final class InboundLabelsFilter extends OncePerRequestFilter implements Ordered {

        private final String version;
        private final Counter received;

        InboundLabelsFilter(String version, Counter received) {
            this.version = version;
            this.received = received;
        }

        @Override
        public int getOrder() {
            return Ordered.HIGHEST_PRECEDENCE + 10;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            return !request.getRequestURI().startsWith("/api/");
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            response.setHeader(VERSION_HEADER, version);
            if ("POST".equals(request.getMethod()) && request.getRequestURI().startsWith("/api/reservations")) {
                received.increment();
            }
            chain.doFilter(request, response);
        }
    }
}
