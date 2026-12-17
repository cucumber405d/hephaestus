package de.ibikus.appa.hephaestus.bdd.steps.compose;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Runs a command line (docker compose, the subprojects' bash scripts). Tests replace it with a recording fake. */
public class Commands {

    public record Result(int exit, String out) {}

    public Result run(List<String> argv, Duration timeout) {
        return run(argv, timeout, null);
    }

    /**
     * Runs the command with {@code stdin} as its input. JSON goes through stdin, not the command line: on Windows the
     * command line quoting drops the double quotes inside an argument. The output goes to a temporary file, not a
     * pipe: a command that writes more than the pipe holds would otherwise block until the timeout.
     */
    public Result run(List<String> argv, Duration timeout, String stdin) {
        Path out = null;
        try {
            out = Files.createTempFile("bdd-cmd-", ".out");
            Process process = new ProcessBuilder(argv)
                    .redirectErrorStream(true)
                    .redirectOutput(out.toFile())
                    .start();
            try (var in = process.getOutputStream()) {
                if (stdin != null) {
                    in.write(stdin.getBytes(StandardCharsets.UTF_8));
                }
            }
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("Timed out after " + timeout.toSeconds() + " s: " + argv + "; output: "
                        + Files.readString(out, StandardCharsets.UTF_8));
            }
            return new Result(process.exitValue(), Files.readString(out, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot run " + argv, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted: " + argv, e);
        } finally {
            if (out != null) {
                out.toFile().delete();
            }
        }
    }

    /**
     * The bash that runs the subprojects' scripts. On Windows a plain "bash" may be WSL's (System32), which knows no
     * C:/ paths: Git Bash is taken first ({@code BDD_BASH} overrides both).
     */
    public static String bash() {
        String override = System.getenv("BDD_BASH");
        if (override != null && !override.isBlank()) {
            return override;
        }
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            List<String> candidates = new java.util.ArrayList<>();
            // Git Bash sets EXEPATH to its install directory (or its bin)
            String exePath = System.getenv("EXEPATH");
            if (exePath != null) {
                candidates.add(exePath + "\\bin\\bash.exe");
                candidates.add(exePath + "\\bash.exe");
            }
            // a Git Bash session puts the usr/bin of Git on the PATH, next to its bin
            for (String dir : System.getenv()
                    .getOrDefault("PATH", System.getenv().getOrDefault("Path", ""))
                    .split(File.pathSeparator)) {
                if (dir.toLowerCase(Locale.ROOT).contains("git")) {
                    candidates.add(dir + "\\bash.exe");
                }
            }
            candidates.add(System.getenv("ProgramFiles") + "\\Git\\bin\\bash.exe");
            candidates.add(System.getenv("LOCALAPPDATA") + "\\Programs\\Git\\bin\\bash.exe");
            for (String candidate : candidates) {
                if (new File(candidate).isFile()) {
                    return candidate;
                }
            }
        }
        return "bash";
    }
}
