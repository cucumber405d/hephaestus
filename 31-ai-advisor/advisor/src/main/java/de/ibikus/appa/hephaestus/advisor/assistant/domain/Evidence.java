package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.util.List;

/** Everything the model was shown for one question. What is not in here, the model has made up. */
public record Evidence(List<Section> sections, List<ItemFact> items) {

    public static final Evidence NONE = new Evidence(List.of(), List.of());

    public static Evidence of(List<Section> sections) {
        return new Evidence(sections, List.of());
    }

    public static Evidence ofItems(List<ItemFact> items) {
        return new Evidence(List.of(), items);
    }

    public boolean isEmpty() {
        return sections.isEmpty() && items.isEmpty();
    }
}
