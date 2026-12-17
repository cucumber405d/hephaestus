package de.ibikus.appa.hephaestus.bdd.steps.http;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class HttpStepsTest {

    @Test
    void everyCallHasAConnectAndAReadTimeout() {
        // a server that accepts but never answers must fail the step, not hang the job until its CI timeout
        Map<String, Object> params =
                Map.copyOf(HttpSteps.defaultConfig().getHttpClientConfig().params());

        assertThat(params)
                .containsEntry("http.connection.timeout", 10_000)
                .containsEntry("http.socket.timeout", 120_000);
    }
}
