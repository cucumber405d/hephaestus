package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web;

import de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web.Cards.AttributeValue;
import de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web.Cards.Card;
import de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web.Cards.Checksum;
import de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web.Cards.HistoryEntry;
import de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web.Cards.NewCard;
import de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web.Cards.Price;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.service.CardService;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.service.Timed;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.AttributeFilter;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Attributes;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Category;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.InvalidValueException;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Item;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.ItemId;
import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Item cards over REST. Every successful answer tells the time the store needed: the duels are measured with it. */
@RestController
@RequestMapping("/api/items")
class ItemsController {

    static final String STORE_TIME = "X-Store-Time-Us";

    private final CardService cards;

    ItemsController(CardService cards) {
        this.cards = cards;
    }

    @PostMapping
    ResponseEntity<Card> create(@RequestBody NewCard card) {
        var created = cards.create(card.toItem());
        var item = created.value();
        return withItem(
                ResponseEntity.created(URI.create("/api/items/" + item.id().value())), created);
    }

    @GetMapping("/{id}")
    ResponseEntity<Card> get(@PathVariable UUID id) {
        return withItem(ResponseEntity.ok(), cards.get(new ItemId(id)));
    }

    @PutMapping("/{id}/price")
    ResponseEntity<Card> changePrice(
            @PathVariable UUID id,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch,
            @RequestBody Price price) {
        return withItem(
                ResponseEntity.ok(), cards.changePrice(new ItemId(id), expectedVersion(ifMatch), price.toMoney()));
    }

    @PutMapping("/{id}/attributes/{name}")
    ResponseEntity<Card> setAttribute(
            @PathVariable UUID id,
            @PathVariable String name,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch,
            @RequestBody AttributeValue value) {
        return withItem(
                ResponseEntity.ok(),
                cards.setAttribute(new ItemId(id), expectedVersion(ifMatch), name, value.required()));
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable UUID id) {
        var deleted = cards.delete(new ItemId(id));
        return timed(ResponseEntity.status(HttpStatus.NO_CONTENT), deleted).build();
    }

    @GetMapping("/{id}/prices")
    ResponseEntity<List<HistoryEntry>> priceHistory(@PathVariable UUID id) {
        var history = cards.priceHistory(new ItemId(id));
        return timed(ResponseEntity.ok(), history)
                .body(history.value().stream().map(HistoryEntry::of).toList());
    }

    /** Either {@code eq}, or {@code from} and {@code to} or one of them. */
    @GetMapping
    ResponseEntity<List<Card>> findByAttribute(
            @RequestParam Category category,
            @RequestParam String attribute,
            @RequestParam(required = false) @Nullable String eq,
            @RequestParam(required = false) @Nullable BigDecimal from,
            @RequestParam(required = false) @Nullable BigDecimal to,
            @RequestParam(defaultValue = "20") int limit) {
        var found = cards.findByAttribute(category, filter(attribute, eq, from, to), limit);
        return timed(ResponseEntity.ok(), found)
                .body(found.value().stream().map(Card::of).toList());
    }

    @GetMapping("/checksum")
    ResponseEntity<Checksum> checksum() {
        var checksum = cards.checksum();
        return timed(ResponseEntity.ok(), checksum).body(new Checksum(checksum.value()));
    }

    private static AttributeFilter filter(
            String attribute, @Nullable String eq, @Nullable BigDecimal from, @Nullable BigDecimal to) {
        if (eq == null) {
            return new AttributeFilter.Range(attribute, from, to);
        }
        if (from != null || to != null) {
            throw new InvalidValueException("eq cannot be combined with from or to");
        }
        return new AttributeFilter.Equal(attribute, Attributes.parse(attribute, eq));
    }

    private static long expectedVersion(@Nullable String ifMatch) {
        if (ifMatch == null) {
            throw new PreconditionRequiredException("Send If-Match with the ETag of the version you are changing");
        }
        return ETags.parseIfMatch(ifMatch);
    }

    private static ResponseEntity<Card> withItem(ResponseEntity.BodyBuilder response, Timed<Item> item) {
        return timed(response, item).eTag(ETags.of(item.value().version())).body(Card.of(item.value()));
    }

    private static ResponseEntity.BodyBuilder timed(ResponseEntity.BodyBuilder response, Timed<?> result) {
        return response.header(STORE_TIME, Long.toString(result.micros()));
    }
}
