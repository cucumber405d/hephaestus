package de.ibikus.appa.hephaestus.modernjava.patterns.composite;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrderPositionTest {

    private static final OrderPosition SWORD = new Piece("sword", Money.eur("120.50"));
    private static final OrderPosition SHEATH = new Piece("sheath", Money.eur("30.00"));
    private static final OrderPosition SHIELD = new Piece("shield", Money.eur("80.00"));

    @Test
    void aKitAnswersTheSameQuestionsAsAPiece() {
        var swordSet = new Kit("sword with sheath", List.of(SWORD, SHEATH));
        var knightSet = new Kit("knight", List.of(swordSet, SHIELD));

        assertThat(List.of(SHIELD, swordSet, knightSet))
                .extracting(OrderPosition::price)
                .containsExactly(Money.eur("80.00"), Money.eur("150.50"), Money.eur("230.50"));
        assertThat(List.of(SHIELD, swordSet, knightSet))
                .extracting(OrderPosition::pieces)
                .containsExactly(1, 2, 3);
    }

    @Test
    void anEmptyKitCostsNothing() {
        assertThat(new Kit("empty", List.of()).price()).isEqualTo(Money.eur("0"));
    }

    @Test
    void aKitCannotBePutIntoItself() {
        var parts = new ArrayList<OrderPosition>(List.of(SWORD));
        var kit = new Kit("sword only", parts);

        parts.add(kit);

        assertThat(kit.pieces()).isEqualTo(1);
    }
}
