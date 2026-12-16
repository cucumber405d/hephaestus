package de.ibikus.appa.hephaestus.bdd.steps.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class MeshStepsTest {

    @Test
    void countsAnswersPerValue() {
        assertThat(MeshSteps.count("200\n200\r\n503\n\n v1 \n")).isEqualTo(Map.of("200", 2, "503", 1, "v1", 1));
    }
}
