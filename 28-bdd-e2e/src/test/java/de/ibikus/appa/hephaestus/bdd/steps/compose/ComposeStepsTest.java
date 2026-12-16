package de.ibikus.appa.hephaestus.bdd.steps.compose;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.Settings;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ComposeStepsTest {

    private final List<String> calls = new ArrayList<>();
    private final Commands fake = new Commands() {
        @Override
        public Result run(List<String> argv, Duration timeout) {
            calls.add(String.join(" ", argv.subList(argv.indexOf("-p") + 1, argv.size())));
            return new Result(0, "");
        }
    };
    private final Settings settings = Settings.load(
            Map.of("repoRoot", Path.of("repo").toString(), "subproject", "06-service-communication")::get);

    @Test
    void stopRegistersStartEvenWhenTheScenarioFails() {
        ScenarioContext context = new ScenarioContext();
        ComposeSteps steps = new ComposeSteps(context, fake, settings);

        steps.serviceStopped("inventory");
        // the scenario body fails here; Cucumber still runs the @After hook
        assertThatThrownBy(() -> {
                    throw new AssertionError("scenario failed");
                })
                .isInstanceOf(AssertionError.class);
        context.cleanUp();

        assertThat(calls).containsExactly("hephaestus-06 stop inventory", "hephaestus-06 start inventory");
    }

    @Test
    void aFailedComposeCommandNamesTheCommand() {
        Commands failing = new Commands() {
            @Override
            public Result run(List<String> argv, Duration timeout) {
                return new Result(1, "no such service: invntory");
            }
        };
        ComposeSteps steps = new ComposeSteps(new ScenarioContext(), failing, settings);
        assertThatThrownBy(() -> steps.serviceStopped("invntory"))
                .hasMessageContaining("stop invntory")
                .hasMessageContaining("no such service");
    }
}
