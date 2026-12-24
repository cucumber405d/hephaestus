package de.ibikus.appa.hephaestus.advisor.assistant.application.port.out;

import de.ibikus.appa.hephaestus.advisor.assistant.domain.ItemFact;
import java.util.List;

/** The tools the workshop offers to a model. */
public interface ItemTools {

    /** @param schema JSON schema of the arguments */
    record Tool(String name, String description, String schema) {}

    /** @param text for the model, also when something went wrong; {@code items} for our own check */
    record Result(String text, List<ItemFact> items) {}

    /** One connection for one question. */
    interface Toolbox extends AutoCloseable {

        List<Tool> tools();

        Result call(String name, String arguments);

        @Override
        void close();
    }

    /** @throws de.ibikus.appa.hephaestus.advisor.assistant.domain.WorkshopUnavailableException the workshop does not answer */
    Toolbox open();
}
