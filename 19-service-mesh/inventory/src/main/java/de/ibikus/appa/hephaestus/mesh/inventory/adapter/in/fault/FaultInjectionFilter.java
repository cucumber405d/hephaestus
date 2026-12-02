package de.ibikus.appa.hephaestus.mesh.inventory.adapter.in.fault;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

/** Applies this pod's faults to API calls ({@code /api/**}): first the delay, then maybe an injected 503. */
class FaultInjectionFilter extends OncePerRequestFilter implements Ordered {

    static final String TYPE = "https://hephaestus.ibikus.de/problems/injected-fault";

    private final Faults faults;

    FaultInjectionFilter(Faults faults) {
        this.faults = faults;
    }

    /** After the version header and the reservation counter, so faulted answers are labelled and counted. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 30;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var delay = faults.delay();
        if (!delay.isZero()) {
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ServletException("Interrupted during an injected delay", e);
            }
        }
        if (faults.shouldFail()) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType("application/problem+json");
            response.getOutputStream()
                    .write(("{\"type\":\"" + TYPE + "\",\"title\":\"Injected fault\",\"status\":503,"
                                    + "\"instance\":\"" + request.getRequestURI() + "\"}")
                            .getBytes(StandardCharsets.UTF_8));
            return;
        }
        chain.doFilter(request, response);
    }
}
