package de.ibikus.appa.hephaestus.bdd.steps.compose;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.Settings;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.When;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Technique: a service of the subproject's Docker Compose stack goes down for a scenario. The stack itself is started
 * by the subproject's {@code scripts/stack-up.sh}; a stopped service is always started again after the scenario.
 */
public class ComposeSteps {

    private static final Duration TIMEOUT = Duration.ofSeconds(120);

    private final ScenarioContext context;
    private final Commands commands;
    private final Settings settings;

    public ComposeSteps(ScenarioContext context, Commands commands) {
        this(context, commands, Settings.current());
    }

    ComposeSteps(ScenarioContext context, Commands commands, Settings settings) {
        this.context = context;
        this.commands = commands;
        this.settings = settings;
    }

    @Given("the compose service {string} is stopped")
    public void serviceStopped(String service) {
        context.onCleanup(() -> compose("start", service));
        compose("stop", service);
    }

    @When("the compose service {string} is started")
    public void serviceStarted(String service) {
        compose("start", service);
    }

    /** Runs a command in a service's container ({@code docker compose exec -T}) and returns its output. */
    public String exec(String service, String... command) {
        List<String> args = new ArrayList<>(List.of("exec", "-T", service));
        args.addAll(List.of(command));
        return compose(args.toArray(String[]::new));
    }

    /** {@code docker compose -f <file> -p <project> <args>}; fails with the output on a non-zero exit. */
    public String compose(String... args) {
        List<String> argv = new ArrayList<>(List.of("docker", "compose"));
        argv.addAll(List.of("-f", settings.composeFileOrDefault().toString()));
        argv.addAll(List.of("-p", settings.composeProject()));
        argv.addAll(List.of(args));
        Commands.Result result = commands.run(argv, TIMEOUT);
        if (result.exit() != 0) {
            throw new IllegalStateException(
                    String.join(" ", argv) + " failed (" + result.exit() + "): " + result.out());
        }
        return result.out();
    }
}
