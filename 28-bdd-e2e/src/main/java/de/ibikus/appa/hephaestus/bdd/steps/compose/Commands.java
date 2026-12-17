package de.ibikus.appa.hephaestus.bdd.steps.compose;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Runs a command line (docker compose). Tests replace it with a recording fake. */
public class Commands {

    public record Result(int exit, String out) {}

    public Result run(List<String> argv, Duration timeout) {
        return run(argv, timeout, null);
    }

    /**
     * Runs the command with {@code stdin} as its input. JSON goes through stdin, not the command line: on Windows the
     * command line quoting drops the double quotes inside an argument.
     */
    public Result run(List<String> argv, Duration timeout, String stdin) {
        try {
            Process process = new ProcessBuilder(argv).redirectErrorStream(true).start();
            try (var in = process.getOutputStream()) {
                if (stdin != null) {
                    in.write(stdin.getBytes(StandardCharsets.UTF_8));
                }
            }
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("Timed out after " + timeout.toSeconds() + " s: " + argv);
            }
            String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return new Result(process.exitValue(), out);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot run " + argv, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted: " + argv, e);
        }
    }
}
