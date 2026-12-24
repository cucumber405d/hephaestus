package de.ibikus.appa.hephaestus.advisor.assistant.application.port.out;

import java.util.List;

/** Turns texts into vectors. Vectors of two models have nothing to do with each other, hence the name. */
public interface Embeddings {

    String model();

    /** @throws de.ibikus.appa.hephaestus.advisor.assistant.domain.ModelUnavailableException the model does not answer */
    List<float[]> embed(List<String> texts);
}
