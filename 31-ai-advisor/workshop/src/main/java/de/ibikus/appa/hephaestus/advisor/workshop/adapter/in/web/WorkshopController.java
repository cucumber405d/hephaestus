package de.ibikus.appa.hephaestus.advisor.workshop.adapter.in.web;

import de.ibikus.appa.hephaestus.advisor.workshop.application.port.out.Workshop;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.BasketChange;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.InvalidRequestException;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.Item;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.ItemNotFoundException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Items and baskets over REST; there is no use case beyond the port's operations. */
@RestController
@RequestMapping("/api")
class WorkshopController {

    record Change(
            @Nullable UUID changeId,
            @Nullable String itemId,
            @Nullable Integer quantity,
            @Nullable BigDecimal expectedPrice) {

        BasketChange toDomain(UUID basketId) {
            if (changeId == null || itemId == null || quantity == null || expectedPrice == null) {
                throw new InvalidRequestException("changeId, itemId, quantity and expectedPrice are required");
            }
            return new BasketChange(changeId, basketId, itemId, quantity, expectedPrice);
        }
    }

    record Line(String itemId, String name, int quantity, BigDecimal price) {}

    record Basket(UUID id, List<Line> items) {}

    private final Workshop workshop;

    WorkshopController(Workshop workshop) {
        this.workshop = workshop;
    }

    @GetMapping("/items/{id}")
    Item item(@PathVariable String id) {
        return workshop.item(id).orElseThrow(() -> new ItemNotFoundException(id));
    }

    @PostMapping("/baskets/{id}/items")
    Basket put(@PathVariable UUID id, @RequestBody Change change) {
        workshop.put(change.toDomain(id));
        return basket(id);
    }

    @GetMapping("/baskets/{id}")
    Basket basket(@PathVariable UUID id) {
        return new Basket(
                id,
                workshop.basket(id).stream()
                        .map(line -> new Line(
                                line.item().id(),
                                line.item().name(),
                                line.quantity(),
                                line.item().price()))
                        .toList());
    }
}
