package de.ibikus.appa.hephaestus.advisor.assistant.application.port.out;

import de.ibikus.appa.hephaestus.advisor.assistant.domain.Page;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Section;
import java.util.List;
import java.util.Map;

/** Sections with their vectors. Everything is kept and looked for per embedding model. */
public interface SectionIndex {

    /** Hash of each page by its slug. */
    Map<String, String> pages(String model);

    /** Writes a page in place of its former sections, {@code vectors} in the order of its sections. */
    void replace(Page page, String hash, String model, List<float[]> vectors);

    /** Removes every page not in {@code slugs} and all that other models have left. */
    void retain(List<String> slugs, String model);

    List<Section> nearest(float[] vector, String model, int limit);

    /** Sections with any of the words of the question, the best match first. */
    List<Section> matching(String question, String model, int limit);
}
