package de.ibikus.appa.hephaestus.polyglot.basket.adapter.in.web;

import de.ibikus.appa.hephaestus.polyglot.basket.application.port.out.BasketStore;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.BasketId;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.InvalidQuantityException;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.QuantityChange;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Baskets over REST. There is no use case beyond the store's operations, so the controller calls the port itself. */
@RestController
@RequestMapping("/api/baskets/{id}")
class BasketsController {

    record Change(@Nullable UUID itemId, @Nullable Integer delta) {

        QuantityChange toDomain() {
            if (itemId == null || delta == null) {
                throw new InvalidQuantityException("itemId and delta are required");
            }
            return new QuantityChange(itemId, delta);
        }
    }

    record Line(UUID itemId, int quantity) {}

    record Basket(UUID id, List<Line> items) {}

    private final BasketStore baskets;

    BasketsController(BasketStore baskets) {
        this.baskets = baskets;
    }

    @PostMapping("/items")
    Basket change(@PathVariable UUID id, @RequestBody Change change) {
        return basket(id, baskets.change(new BasketId(id), change.toDomain()));
    }

    @GetMapping
    Basket find(@PathVariable UUID id) {
        return basket(id, baskets.find(new BasketId(id)));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        baskets.delete(new BasketId(id));
    }

    private static Basket basket(UUID id, Map<UUID, Integer> quantities) {
        return new Basket(
                id,
                quantities.entrySet().stream()
                        .map(entry -> new Line(entry.getKey(), entry.getValue()))
                        .toList());
    }
}
