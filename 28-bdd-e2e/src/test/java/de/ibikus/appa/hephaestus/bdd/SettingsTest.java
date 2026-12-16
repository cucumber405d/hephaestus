package de.ibikus.appa.hephaestus.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsTest {

    @TempDir
    Path repo;

    private Settings settings(String subproject) {
        return Settings.load(Map.of("repoRoot", repo.toString(), "subproject", subproject)::get);
    }

    @Test
    void featuresDirFailsForUnknownSubproject() {
        assertThatThrownBy(() -> settings("99-none").featuresDir())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("99-none")
                .hasMessageContaining("e2e");
    }

    @Test
    void featuresDirFailsWhenNoFeatureFiles() throws IOException {
        Files.createDirectories(repo.resolve("06-x/e2e/features"));
        assertThatThrownBy(() -> settings("06-x").featuresDir()).hasMessageContaining("No *.feature files");
    }

    @Test
    void featuresDirFindsFeatures() throws IOException {
        Path dir = Files.createDirectories(repo.resolve("06-x/e2e/features"));
        Files.writeString(dir.resolve("a.feature"), "Feature: a\n");
        assertThat(settings("06-x").featuresDir())
                .isEqualTo(dir.toAbsolutePath().normalize());
    }

    @Test
    void pathsResolveWithBothSeparators() {
        assertThat(Settings.toPath("a\\b\\c.yaml", false)).isEqualTo(Path.of("a/b/c.yaml"));
        assertThat(Settings.toPath("a/b/c.yaml", false)).isEqualTo(Path.of("a/b/c.yaml"));
    }

    @Test
    void gitBashDrivePathBecomesAWindowsPathOnWindowsOnly() {
        assertThat(Settings.toPath("/c/Users/x", true).toString().replace('\\', '/'))
                .isEqualTo("C:/Users/x");
        assertThat(Settings.toPath("/c/Users/x", false)).isEqualTo(Path.of("/c/Users/x"));
    }

    @Test
    void composeFileResolvesFromTheRepositoryRoot() {
        Settings s = Settings.load(Map.of("repoRoot", repo.toString(), "composeFile", "06-x\\compose.yaml")::get);
        assertThat(s.composeFile())
                .contains(repo.resolve("06-x/compose.yaml").toAbsolutePath().normalize());
    }
}
