package de.ibikus.appa.hephaestus.advisor.assistant;

import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Embeddings;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ModelUnavailableException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Letter triples hashed into a vector, as the stub of the stack does it: alike in spelling is near. Can be away. */
public class FakeEmbeddings implements Embeddings {

    public volatile boolean available = true;
    /** So many calls succeed, the ones after them do not. */
    public volatile int fails = Integer.MAX_VALUE;

    public volatile String model = "fake";
    public final List<String> embedded = new ArrayList<>();

    @Override
    public String model() {
        return model;
    }

    @Override
    public synchronized List<float[]> embed(List<String> texts) {
        if (!available || fails-- <= 0) {
            throw new ModelUnavailableException("away", null);
        }
        embedded.addAll(texts);
        return texts.stream().map(FakeEmbeddings::vector).toList();
    }

    private static float[] vector(String text) {
        var vector = new float[64];
        var letters = text.toLowerCase(Locale.GERMAN).replaceAll("[^\\p{L}]+", " ");
        for (int i = 0; i + 3 <= letters.length(); i++) {
            vector[Math.floorMod(letters.substring(i, i + 3).hashCode(), vector.length)] += 1;
        }
        vector[0] += 0.01f;
        return vector;
    }
}
