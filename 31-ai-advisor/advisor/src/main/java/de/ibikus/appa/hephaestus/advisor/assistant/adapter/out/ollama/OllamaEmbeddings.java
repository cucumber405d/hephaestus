package de.ibikus.appa.hephaestus.advisor.assistant.adapter.out.ollama;

import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Embeddings;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ModelUnavailableException;
import java.util.List;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class OllamaEmbeddings implements Embeddings {

    private final EmbeddingModel embedding;
    private final String name;

    OllamaEmbeddings(EmbeddingModel embedding, @Value("${spring.ai.ollama.embedding.model}") String name) {
        this.embedding = embedding;
        this.name = name;
    }

    @Override
    public String model() {
        return name;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        try {
            return embedding.embed(texts);
        } catch (RuntimeException e) {
            throw new ModelUnavailableException("The embedding model " + name + " does not answer", e);
        }
    }
}
