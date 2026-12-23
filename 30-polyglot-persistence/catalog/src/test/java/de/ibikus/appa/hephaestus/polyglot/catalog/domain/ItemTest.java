package de.ibikus.appa.hephaestus.polyglot.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class ItemTest {

    private static final Money PRICE = Money.of("120.50", "EUR");

    @ParameterizedTest
    @EnumSource(Category.class)
    void everyCategoryRequiresItsAttribute(Category category) {
        assertThatThrownBy(() -> item(category, Map.of("steel", "C60")))
                .isInstanceOf(InvalidValueException.class)
                .hasMessageContaining("requires");
    }

    @Test
    void unknownAttributeIsRejected() {
        assertThatThrownBy(() -> item(Category.WEAPONS, Map.of("bladeLengthCm", 90, "colour", "red")))
                .isInstanceOf(InvalidValueException.class)
                .hasMessageContaining("colour");
    }

    @Test
    void attributeOfAnotherCategoryIsRejected() {
        assertThatThrownBy(() -> item(Category.WEAPONS, Map.of("bladeLengthCm", 90, "plates", 12)))
                .isInstanceOf(InvalidValueException.class)
                .hasMessageContaining("plates");
    }

    @Test
    void plateCountIsAWholeNumber() {
        assertThatThrownBy(() -> item(Category.ARMOR, Map.of("plates", 12.5)))
                .isInstanceOf(InvalidValueException.class)
                .hasMessageContaining("whole");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-3", "1E+999999999", "1E+2147483647", "0.0001"})
    void impossibleNumbersAreRejected(String length) {
        assertThatThrownBy(() -> item(Category.WEAPONS, Map.of("bladeLengthCm", new BigDecimal(length))))
                .isInstanceOf(InvalidValueException.class);
    }

    @Test
    void textForANumberIsRejected() {
        assertThatThrownBy(() -> item(Category.WEAPONS, Map.of("bladeLengthCm", "long")))
                .isInstanceOf(InvalidValueException.class);
    }

    @Test
    void equalNumbersAreEqualHoweverTheyWereWritten() {
        var written = item(Category.WEAPONS, Map.of("bladeLengthCm", new BigDecimal("90.50")));
        var parsed = item(Category.WEAPONS, Map.of("bladeLengthCm", 90.5));

        assertThat(written.attributes()).isEqualTo(parsed.attributes());
        assertThat(item(Category.ARMOR, Map.of("plates", new BigDecimal("1.2E+2")))
                        .attributes()
                        .values())
                .containsEntry("plates", new BigDecimal("120"));
    }

    @Test
    void everyChangeRaisesTheVersion() {
        var created = item(Category.WEAPONS, Map.of("bladeLengthCm", 90));

        assertThat(created.version()).isEqualTo(1);
        assertThat(created.withPrice(Money.of("99", "EUR")).version()).isEqualTo(2);
        assertThat(created.withAttribute("steel", "C60").version()).isEqualTo(2);
    }

    private static Item item(Category category, Map<String, Object> attributes) {
        return Item.create("Langschwert", null, category, PRICE, new Attributes(attributes));
    }
}
