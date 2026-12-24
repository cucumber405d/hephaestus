package de.ibikus.appa.hephaestus.modernjava.patterns.interpreter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RuleTest {

    private static final Item SWORD = new Item("weapons", new BigDecimal("120.50"));

    @ParameterizedTest
    @CsvSource({
        "category = weapons, true",
        "category = armor, false",
        "price < 200, true",
        "price < 120.50, false",
        "not category = armor, true",
        "category = weapons and price < 100, false",
        "category = armor and price < 200, false",
        "category = armor or price < 200, true",
    })
    void evaluatesTheExpressionForAnItem(String text, boolean expected) {
        assertThat(RuleParser.parse(text).matches(SWORD)).isEqualTo(expected);
    }

    @Test
    void andBindsTighterThanOrAndParenthesesOverrideIt() {
        assertThat(RuleParser.parse("category = weapons or price < 200 and price < 100")
                        .matches(SWORD))
                .isTrue();
        assertThat(RuleParser.parse("(category = weapons or price < 200) and price < 100")
                        .matches(SWORD))
                .isFalse();
    }

    @Test
    void theTreeCanBeWrittenBackAndReadAgain() {
        var rule = RuleParser.parse("not (category = weapons or price < 200) and price < 100");

        assertThat(rule.asText()).isEqualTo("(not (category = weapons or price < 200) and price < 100)");
        assertThat(RuleParser.parse(rule.asText())).isEqualTo(rule);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "price <",
                "price = 5",
                "price < cheap",
                "category = weapons price < 5",
                "(price < 5",
                "colour = red"
            })
    void rejectsATextOutsideTheGrammar(String text) {
        assertThatThrownBy(() -> RuleParser.parse(text)).isInstanceOf(IllegalArgumentException.class);
    }
}
