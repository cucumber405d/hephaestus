package de.ibikus.appa.hephaestus.advisor.assistant.adapter.out.handbook;

import de.ibikus.appa.hephaestus.advisor.assistant.HandbookProperties;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Handbook;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Page;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

/** Markdown files on the class path, and whatever {@code HANDBOOK_EXTRA} names besides. */
@Component
class HandbookFiles implements Handbook {

    private final HandbookProperties properties;

    HandbookFiles(HandbookProperties properties) {
        this.properties = properties;
    }

    @Override
    public List<Page> pages() {
        var resolver = new PathMatchingResourcePatternResolver();
        var pages = new ArrayList<Page>();
        try {
            for (var pattern : Stream.concat(
                            Stream.of("classpath*:handbook/*.md"),
                            Stream.of(properties.extra()).filter(extra -> !extra.isBlank()))
                    .toList()) {
                for (Resource file : resolver.getResources(pattern)) {
                    var name = file.getFilename();
                    pages.add(Page.parse(
                            name == null ? "page" : name.replaceFirst("\\.md$", ""),
                            file.getContentAsString(StandardCharsets.UTF_8)));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return pages;
    }
}
