package de.ibikus.appa.hephaestus.bdd.steps.scripts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.bdd.Settings;
import de.ibikus.appa.hephaestus.bdd.steps.compose.Commands;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SubprojectLibTest {

    private final List<List<String>> calls = new ArrayList<>();
    private final Settings settings = Settings.load(Map.of(
            "repoRoot", Path.of("repo").toAbsolutePath().toString(), "subproject", "20-progressive-delivery")::get);

    private Commands answering(int exit, String out) {
        return new Commands() {
            @Override
            public Result run(List<String> argv, Duration timeout, String stdin) {
                calls.add(argv);
                return new Result(exit, out);
            }

            @Override
            public Result run(List<String> argv, Duration timeout) {
                return run(argv, timeout, null);
            }
        };
    }

    @Test
    void theFunctionAndItsArgumentsArePositionalNotPartOfTheScript() {
        SubprojectLib lib = new SubprojectLib(answering(0, "v2 20\r\n"), settings);

        assertThat(lib.call("versions_seen", "20")).isEqualTo("v2 20");

        List<String> argv = calls.getFirst();
        String script = argv.get(2);
        assertThat(argv.get(1)).isEqualTo("-c");
        assertThat(script).contains("source scripts/lib.sh").doesNotContain("versions_seen");
        assertThat(argv.subList(4, argv.size()))
                .containsExactly(
                        Path.of("repo")
                                .toAbsolutePath()
                                .resolve("20-progressive-delivery")
                                .toString()
                                .replace('\\', '/'),
                        "versions_seen",
                        "20");
    }

    @Test
    void aFailingFunctionNamesItselfAndItsOutput() {
        SubprojectLib lib = new SubprojectLib(answering(1, "FAIL  faults on 10.0.0.7"), settings);

        assertThatThrownBy(() -> lib.call("faults_on", "10.0.0.7", "0.3", "0"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("faults_on 10.0.0.7 0.3 0")
                .hasMessageContaining("FAIL  faults on 10.0.0.7");
    }

    @Test
    void aStatusCallReportsTheExitWithoutFailing() {
        SubprojectLib lib = new SubprojectLib(answering(1, ""), settings);

        assertThat(lib.succeeds("k6_running", "bdd")).isFalse();
    }
}
