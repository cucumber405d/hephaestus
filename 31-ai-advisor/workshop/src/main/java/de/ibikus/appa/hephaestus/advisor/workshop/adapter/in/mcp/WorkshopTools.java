package de.ibikus.appa.hephaestus.advisor.workshop.adapter.in.mcp;

import de.ibikus.appa.hephaestus.advisor.workshop.application.port.out.Workshop;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.Category;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.Item;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.ItemNotFoundException;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.ItemQuery;
import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/**
 * What a model may do in the workshop: look. Putting something into a basket is REST for a person's confirmation
 * (ADR-0046); there is no tool for it, so no prompt can talk a model into it.
 */
@Component
class WorkshopTools {

    private final Workshop workshop;

    WorkshopTools(Workshop workshop) {
        this.workshop = workshop;
    }

    @McpTool(
            name = "findItems",
            description =
                    "Sucht Artikel der Schmiede. Liefert Artikelnummer, Name, Beschreibung, Preis in Euro und Bestand.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    List<Item> findItems(
            @McpToolParam(description = "Suchwörter, zum Beispiel: Hammer Esche", required = false) @Nullable
                    String text,
            @McpToolParam(description = "WEAPONS, ARMOR oder TOOLS", required = false) @Nullable Category category,
            @McpToolParam(description = "Höchstpreis in Euro", required = false) @Nullable BigDecimal maxPrice) {
        return workshop.find(new ItemQuery(text, category, maxPrice, ItemQuery.MAX_LIMIT));
    }

    // tag::tool[]
    @McpTool(
            name = "stockOf",
            description = "Aktueller Preis und Bestand eines Artikels.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))
    Item stockOf(@McpToolParam(description = "Artikelnummer, zum Beispiel HA-301") String itemId) {
        return workshop.item(itemId).orElseThrow(() -> new ItemNotFoundException(itemId));
    }
    // end::tool[]
}
