package de.ibikus.appa.hephaestus.bdd.steps.wait;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class LogWaitTest {

    private static final String LOG = "l1\nl2\nl3\nl4\nl5\nl6\nl7";

    @Test
    void logsWaitTimesOutWithTheLastLines() {
        assertThatThrownBy(() -> LogWait.until("inspector", Duration.ofSeconds(1), () -> LOG, "inspected id=x"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("'inspected id=x' not logged within 1 s")
                .hasMessageContaining("l3\nl4\nl5\nl6\nl7")
                .hasMessageNotContaining("l2");
    }

    @Test
    void logsWaitReturnsOnceTheLineAppears() {
        int[] calls = {0};
        assertThatCode(() -> LogWait.until("inspector", Duration.ofSeconds(10), () -> ++calls[0] < 2 ? "" : LOG, "l7"))
                .doesNotThrowAnyException();
    }
}
