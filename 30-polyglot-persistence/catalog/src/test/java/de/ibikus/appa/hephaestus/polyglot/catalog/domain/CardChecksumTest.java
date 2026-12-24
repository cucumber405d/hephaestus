package de.ibikus.appa.hephaestus.polyglot.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The same example in catalog and search: whoever changes the format in one of them breaks a test here. */
class CardChecksumTest {

    @Test
    void keepsTheSharedFormat() {
        var checksum = new CardChecksum();
        checksum.add(UUID.fromString("0198a000-0000-7000-8000-000000000001"), 3);
        checksum.add(UUID.fromString("0198a000-0000-7000-8000-000000000002"), 1);

        assertThat(checksum.value()).isEqualTo("2:cb6fd4f04b6c");
    }
}
