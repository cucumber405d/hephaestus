package de.ibikus.appa.hephaestus.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Runs before {@link BddRunner} (Failsafe, alphabetical): the subproject has feature files. */
class BddPreflight {

    @Test
    void subprojectHasFeatures() {
        assertThat(Settings.current().featuresDir()).isDirectory();
    }
}
