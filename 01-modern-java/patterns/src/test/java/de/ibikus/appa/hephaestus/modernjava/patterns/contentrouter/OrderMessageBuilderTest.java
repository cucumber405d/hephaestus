package de.ibikus.appa.hephaestus.modernjava.patterns.contentrouter;

import static de.ibikus.appa.hephaestus.modernjava.patterns.contentrouter.OrderMessageBuilder.anOrder;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OrderMessageBuilderTest {

    @Test
    void oneCallChangesOneThing() {
        assertThat(anOrder().express().build())
                .usingRecursiveComparison()
                .ignoringFields("express")
                .isEqualTo(anOrder().build());
        assertThat(anOrder().express().build().express()).isTrue();
        assertThat(anOrder().build().express()).isFalse();
    }

    @Test
    void aSharedBuilderIsNotSpoiledByATest() {
        var shared = anOrder().withTotal("300.00");

        shared.express().withTotal("1.00");

        assertThat(shared.build()).isEqualTo(anOrder().withTotal("300.00").build());
    }
}
