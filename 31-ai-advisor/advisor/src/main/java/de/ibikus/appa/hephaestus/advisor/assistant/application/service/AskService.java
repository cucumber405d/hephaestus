package de.ibikus.appa.hephaestus.advisor.assistant.application.service;

import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Brain;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.ItemTools;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Answer;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.AnswerCheck;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Draft;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Evidence;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Found;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.History;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ItemFact;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Proposal;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Reply;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Route;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Routed;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Section;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.WorkshopUnavailableException;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** One question from the first word to the checked answer. The model writes, the code decides what gets out. */
@Service
public class AskService {

    /** The refusals are fixed texts: what the model would say instead of an answer is not checked by anybody. */
    static final String UNKNOWN = "Das weiß ich leider nicht. Bitte fragen Sie direkt in der Werkstatt nach.";

    static final String OFF_TOPIC = "Dazu kann ich nichts sagen. Fragen Sie mich gern nach unserer Schmiede.";
    static final String NO_CATALOG =
            "Der Katalog ist gerade nicht erreichbar. Bitte versuchen Sie es später noch einmal.";

    private static final int SECTIONS = 5;

    private static final Logger LOG = LoggerFactory.getLogger(AskService.class);

    private final Brain brain;
    private final HandbookService handbook;
    private final ItemTools tools;
    private final ProposalService proposals;
    private final ConversationService conversations;
    private final Deadline deadline;

    AskService(
            Brain brain,
            HandbookService handbook,
            ItemTools tools,
            ProposalService proposals,
            ConversationService conversations,
            Deadline deadline) {
        this.brain = brain;
        this.handbook = handbook;
        this.tools = tools;
        this.proposals = proposals;
        this.conversations = conversations;
        this.deadline = deadline;
    }

    public Answer ask(UUID conversationId, String question) {
        conversations.requireBudget(conversationId);
        var history = conversations.history(conversationId);
        var meter = new Meter();
        Answer answer;
        try {
            answer = deadline.within(() -> answer(conversationId, question, history, meter));
        } finally {
            // a question that failed has cost its tokens too
            conversations.spend(conversationId, meter.tokens);
        }
        conversations.remember(conversationId, question, answer);
        return answer;
    }

    private Answer answer(UUID conversationId, String question, History history, Meter meter) {
        var routed = meter.count(brain.route(question, history));
        if (routed.route() == Route.OTHER) {
            return refusal(OFF_TOPIC, meter);
        }
        Evidence evidence;
        try {
            // What an item is and what it costs the workshop knows; how it is delivered or paid stands in the handbook
            var items = routed.route() == Route.ITEMS ? lookUp(question, history, meter) : List.<ItemFact>of();
            evidence = new Evidence(sections(searchText(question, routed, history)), items);
        } catch (WorkshopUnavailableException e) {
            LOG.warn("No answer about items: {}", e.toString());
            return refusal(NO_CATALOG, meter);
        }
        if (evidence.isEmpty()) {
            return refusal(UNKNOWN, meter);
        }
        var draft = meter.count(brain.answer(routed.route(), question, evidence, history));
        var problems = problems(draft, question, evidence);
        if (!problems.isEmpty()) {
            LOG.info("The draft is repaired: {}", problems);
            draft = meter.count(brain.repair(routed.route(), question, evidence, draft, problems));
            problems = problems(draft, question, evidence);
        }
        if (!draft.answerable() || !problems.isEmpty()) {
            LOG.info("No answer: answerable {}, {}", draft.answerable(), problems);
            return refusal(UNKNOWN, meter);
        }
        return accepted(conversationId, draft, evidence, meter);
    }

    private List<Section> sections(String text) {
        return handbook.search(text, SECTIONS).stream().map(Found::section).toList();
    }

    /**
     * The rewritten question is needed when it leans on the conversation ("And what does it cost?"), and even then the
     * customer's own words are searched as well: a model may return anything in place of a question.
     */
    private static String searchText(String question, Routed routed, History history) {
        return history.isEmpty() ? question : routed.query() + "\n" + question;
    }

    private List<ItemFact> lookUp(String question, History history, Meter meter) {
        try (var toolbox = tools.open()) {
            return meter.count(brain.lookUp(question, history, toolbox));
        }
    }

    /** A draft that says "I cannot answer" has nothing to check. */
    private static List<String> problems(Draft draft, String question, Evidence evidence) {
        return draft.answerable() ? AnswerCheck.problems(draft, question, evidence) : List.of();
    }

    private Answer accepted(UUID conversationId, Draft draft, Evidence evidence, Meter meter) {
        var wish = draft.wish();
        Proposal proposal = null;
        if (wish != null) {
            var item = evidence.items().stream()
                    .filter(shown -> shown.id().equals(wish.itemId()))
                    .findFirst()
                    .orElseThrow();
            proposal = proposals.propose(conversationId, wish, item);
        }
        return new Answer(
                UUID.randomUUID(),
                draft.text(),
                evidence.sections().stream()
                        .filter(section -> draft.names(section.id()))
                        .toList(),
                evidence.items().stream().filter(item -> draft.names(item.id())).toList(),
                proposal,
                false,
                meter.tokens);
    }

    private static Answer refusal(String text, Meter meter) {
        return new Answer(UUID.randomUUID(), text, List.of(), List.of(), null, true, meter.tokens);
    }

    private static final class Meter {

        /** Written by the thread of the question, read by the one that waits for it. */
        private volatile int tokens;

        <T> T count(Reply<T> reply) {
            tokens += reply.tokens();
            return reply.value();
        }
    }
}
