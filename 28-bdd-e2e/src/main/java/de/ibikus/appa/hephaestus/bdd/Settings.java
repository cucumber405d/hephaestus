package de.ibikus.appa.hephaestus.bdd;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Where the scenarios run: the repository, the subproject under test and its environment. Read from system properties
 * (set by the POM or {@code -D}) with {@code BDD_*} environment variables as overrides. Steps never bring up an
 * environment; these values only point at one that the subproject's own scripts started.
 */
public record Settings(Path repoRoot, String subproject, URI baseUrl, Optional<Path> composeFile, String namespace) {

    private static Settings current;

    /** The settings of this JVM, read once. */
    public static synchronized Settings current() {
        if (current == null) {
            current = load(key -> {
                String env = System.getenv("BDD_" + key.toUpperCase(Locale.ROOT));
                return env != null && !env.isBlank() ? env : System.getProperty(key);
            });
        }
        return current;
    }

    /** Settings from any source of named values (tests pass a map). */
    public static Settings load(Function<String, String> source) {
        boolean windows =
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
        Path root = toPath(orDefault(source.apply("repoRoot"), ".."), windows)
                .toAbsolutePath()
                .normalize();
        String subproject = orDefault(source.apply("subproject"), "none");
        URI baseUrl = URI.create(orDefault(source.apply("baseUrl"), "http://localhost:8080"));
        Optional<Path> compose = Optional.ofNullable(source.apply("composeFile"))
                .filter(s -> !s.isBlank())
                .map(s -> root.resolve(toPath(s, windows)).normalize());
        String namespace = orDefault(source.apply("namespace"), "default");
        return new Settings(root, subproject, baseUrl, compose, namespace);
    }

    /** The Compose project of the subproject, as its scripts name it: {@code hephaestus-06} for 06-…. */
    public String composeProject() {
        return "hephaestus-" + subproject.split("-", 2)[0];
    }

    /** The Compose file: {@code -DcomposeFile}, else {@code <subproject>/compose.yaml}. */
    public Path composeFileOrDefault() {
        return composeFile.orElse(repoRoot.resolve(subproject).resolve("compose.yaml"));
    }

    /** The feature files of the subproject; fails, naming the path, when there are none. */
    public Path featuresDir() {
        Path dir = repoRoot.resolve(subproject).resolve("e2e").resolve("features");
        if (!Files.isDirectory(dir)) {
            throw new IllegalStateException("No features for subproject '" + subproject + "': " + dir + " is missing");
        }
        try (Stream<Path> files = Files.walk(dir)) {
            if (files.noneMatch(f -> f.toString().endsWith(".feature"))) {
                throw new IllegalStateException("No *.feature files in " + dir);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return dir;
    }

    /**
     * A path as Git Bash, Windows or Linux spell it: backslashes become slashes, and on Windows the Git Bash form
     * {@code /c/Users/...} becomes {@code C:/Users/...}.
     */
    static Path toPath(String raw, boolean windows) {
        String s = raw.replace('\\', '/');
        if (windows && s.matches("^/[a-zA-Z]/.*")) {
            s = Character.toUpperCase(s.charAt(1)) + ":" + s.substring(2);
        }
        return Path.of(s);
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
