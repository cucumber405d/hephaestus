package de.ibikus.appa.hephaestus.advisor.assistant.application.service;

import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Embeddings;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.SectionIndex;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Found;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.HandbookNotReadyException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Page;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.RankFusion;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Section;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Loads the handbook into the index and searches it by meaning and by words at once. */
@Service
public class HandbookService {

    /** How many candidates each of the two searches names. */
    private static final int CANDIDATES = 20;

    private static final Logger LOG = LoggerFactory.getLogger(HandbookService.class);

    private final Embeddings embeddings;
    private final SectionIndex index;

    /** The model whose vectors cover the whole handbook; null until this process has loaded it. */
    private volatile @Nullable String loaded;

    HandbookService(Embeddings embeddings, SectionIndex index) {
        this.embeddings = embeddings;
        this.index = index;
    }

    /** Only new and changed pages go through the model: loading the same handbook again costs nothing. */
    public void load(List<Page> pages) {
        var model = embeddings.model();
        var known = index.pages(model);
        int written = 0;
        for (var page : pages) {
            var hash = sha256(page.source());
            if (hash.equals(known.get(page.slug()))) {
                continue;
            }
            var texts = page.sections().stream()
                    .map(section -> section.title() + "\n" + section.text())
                    .toList();
            index.replace(page, hash, model, embeddings.embed(texts));
            written++;
        }
        index.retain(pages.stream().map(Page::slug).toList(), model);
        loaded = model;
        LOG.info("Handbook: {} pages, {} of them new or changed, vectors by {}", pages.size(), written, model);
    }

    public List<Found> search(String question, int limit) {
        var model = embeddings.model();
        // Half a handbook would answer the other half of the questions with "I do not know"
        if (!model.equals(loaded)) {
            throw new HandbookNotReadyException();
        }
        var vector = embeddings.embed(List.of(question)).getFirst();
        List<List<Section>> lists =
                List.of(index.nearest(vector, model, CANDIDATES), index.matching(question, model, CANDIDATES));
        return RankFusion.merge(lists, limit).stream()
                .map(ranked -> new Found(ranked.value(), ranked.score()))
                .toList();
    }

    private static String sha256(String text) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
