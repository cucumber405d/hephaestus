package de.ibikus.appa.hephaestus.bdd.steps.scripts;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.Settings;
import de.ibikus.appa.hephaestus.bdd.steps.compose.Commands;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Calls a function of the subproject's {@code scripts/lib.sh} (20, 21): the mechanics of a cluster drill (probe pods,
 * fault injection, k6, Prometheus, alert-sink) stay in one place, shared by the bash e2e and the scenarios. The function
 * and its arguments are positional parameters of {@code bash -c}, never part of the script text: no quoting.
 */
public class SubprojectLib {

    // cleanup_lib (21): revokes OpenBao tokens, stops the port-forward, removes the private temp directory
    private static final String SCRIPT = "cd \"$1\" && mkdir -p target && source scripts/lib.sh"
            + " && { ! declare -F cleanup_lib >/dev/null || trap cleanup_lib EXIT; } && shift && \"$@\"";
    private static final Duration DEFAULT_TIMEOUT = Duration.ofMinutes(10);

    private final Commands commands;
    private final Settings settings;

    public SubprojectLib(Commands commands) {
        this(commands, Settings.current());
    }

    SubprojectLib(Commands commands, Settings settings) {
        this.commands = commands;
        this.settings = settings;
    }

    /** Runs the function; fails with its output unless it exits 0. Returns the output without carriage returns. */
    public String call(String function, String... args) {
        return call(DEFAULT_TIMEOUT, function, args);
    }

    public String call(Duration timeout, String function, String... args) {
        Commands.Result r = run(timeout, function, args);
        assertThat(r.exit())
                .as("%s %s: %s", function, String.join(" ", args), r.out())
                .isZero();
        return clean(r.out());
    }

    /** True when the function exits 0 (predicates such as k6_running, sink_seen). */
    public boolean succeeds(String function, String... args) {
        return run(DEFAULT_TIMEOUT, function, args).exit() == 0;
    }

    /** Runs the function and ignores its result (cleanup). */
    public void quietly(String function, String... args) {
        try {
            run(DEFAULT_TIMEOUT, function, args);
        } catch (RuntimeException ignored) {
            // cleanup must not hide the scenario's own failure
        }
    }

    private Commands.Result run(Duration timeout, String function, String... args) {
        List<String> argv = new ArrayList<>(List.of(Commands.bash(), "-c", SCRIPT, "lib"));
        argv.add(settings.repoRoot().resolve(settings.subproject()).toString().replace('\\', '/'));
        argv.add(function);
        argv.addAll(List.of(args));
        return commands.run(argv, timeout);
    }

    private static String clean(String out) {
        return out.replace("\r", "").strip();
    }
}
