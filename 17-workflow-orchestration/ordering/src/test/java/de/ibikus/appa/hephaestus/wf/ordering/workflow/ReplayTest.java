package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import io.temporal.testing.WorkflowReplayer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The determinism guard: histories of real v1 workflows, recorded once, replayed against the current code in every
 * build. A change that would make running v1 workflows take a different path breaks the build here, not production.
 */
class ReplayTest {

    @ParameterizedTest
    @ValueSource(strings = {"v1-confirmed-received.json", "v1-reminded-received.json", "v1-closed.json"})
    void v1HistoriesReplayAgainstCurrentCode(String file) throws Exception {
        WorkflowReplayer.replayWorkflowExecution(history(file), OrderWorkflowImpl.class);
    }

    static String history(String file) throws IOException {
        try (var in = ReplayTest.class.getResourceAsStream("/histories/" + file)) {
            assertThat(in)
                    .as("fixture %s (record with -Dhistories.record=true)", file)
                    .isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
