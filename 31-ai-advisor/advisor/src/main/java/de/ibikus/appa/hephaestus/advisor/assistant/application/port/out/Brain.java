package de.ibikus.appa.hephaestus.advisor.assistant.application.port.out;

import de.ibikus.appa.hephaestus.advisor.assistant.domain.Draft;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Evidence;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.History;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ItemFact;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Reply;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Route;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Routed;
import java.util.List;

/**
 * The language model. Each method is one task with its own prompt.
 *
 * <p>All methods throw {@link de.ibikus.appa.hephaestus.advisor.assistant.domain.ModelUnavailableException} when it does not answer in time.
 */
public interface Brain {

    Reply<Routed> route(String question, History history);

    /** Lets the model use the tools until it has seen enough, and returns the items they have shown. */
    Reply<List<ItemFact>> lookUp(String question, History history, ItemTools.Toolbox toolbox);

    Reply<Draft> answer(Route route, String question, Evidence evidence, History history);

    /** A second try, told what was wrong with the first. */
    Reply<Draft> repair(Route route, String question, Evidence evidence, Draft bad, List<String> problems);

    Reply<String> summarise(History history);
}
