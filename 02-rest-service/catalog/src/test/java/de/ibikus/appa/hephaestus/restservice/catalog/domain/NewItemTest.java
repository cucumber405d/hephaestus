package de.ibikus.appa.hephaestus.restservice.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class NewItemTest {

    private static final Money PRICE = Money.of("1.00", "EUR");

    @Test
    void descriptionAtTheLimitIsAccepted() {
        var description = "d".repeat(NewItem.MAX_DESCRIPTION_LENGTH);
        assertThat(new NewItem("Sword", description, PRICE, CategoryId.newId()).description())
                .hasSize(NewItem.MAX_DESCRIPTION_LENGTH);
    }

    @Test
    void descriptionAboveTheLimitIsRejected() {
        var description = "d".repeat(NewItem.MAX_DESCRIPTION_LENGTH + 1);
        assertThatThrownBy(() -> new NewItem("Sword", description, PRICE, CategoryId.newId()))
                .isInstanceOf(InvalidValueException.class);
    }

    @Test
    void ofRejectsMissingRequiredValuesAsInvalid() {
        assertThatThrownBy(() -> NewItem.of("Sword", null, null, CategoryId.newId()))
                .isInstanceOf(InvalidValueException.class);
        assertThatThrownBy(() -> NewItem.of("Sword", null, PRICE, null)).isInstanceOf(InvalidValueException.class);
        assertThatThrownBy(() -> NewItem.of(null, null, PRICE, CategoryId.newId()))
                .isInstanceOf(InvalidValueException.class);
    }
}
