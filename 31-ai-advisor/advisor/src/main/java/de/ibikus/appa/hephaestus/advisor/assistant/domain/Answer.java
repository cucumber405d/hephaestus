package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What the customer gets. Names and prices of the items come from the workshop, not from the text of the model. */
public record Answer(
        UUID id,
        String text,
        List<Section> sources,
        List<ItemFact> items,
        @Nullable Proposal proposal,
        boolean refused,
        int tokens) {}
