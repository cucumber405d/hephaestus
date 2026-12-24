package de.ibikus.appa.hephaestus.advisor.assistant.adapter.out.ollama;

import de.ibikus.appa.hephaestus.advisor.assistant.domain.Draft;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Evidence;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.History;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;

/**
 * The texts the model gets. The rules are the system message; everything that comes from outside stands in tags of the user
 * message, and nothing in it can close its tag.
 */
final class Prompts {

    private Prompts() {}

    static String system(String task) {
        try {
            return new ClassPathResource("prompts/" + task + ".st")
                    .getContentAsString(StandardCharsets.UTF_8)
                    .replace("\r\n", "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String question(String question, History history) {
        return conversation(history) + "<frage>" + escape(question) + "</frage>";
    }

    static String evidence(String question, Evidence evidence, History history) {
        var text = new StringBuilder(conversation(history));
        evidence.sections()
                .forEach(section -> text.append("<dokument id=\"%s\" titel=\"%s\">\n%s\n</dokument>\n"
                        .formatted(section.id(), escape(section.title()), escape(section.text()))));
        evidence.items()
                .forEach(item ->
                        text.append("<artikel id=\"%s\" preis=\"%s Euro\" bestand=\"%d\">\n%s: %s\n</artikel>\n"
                                .formatted(
                                        escape(item.id()),
                                        item.price()
                                                .setScale(2, RoundingMode.HALF_UP)
                                                .toPlainString()
                                                .replace('.', ','),
                                        item.stock(),
                                        escape(item.name()),
                                        escape(item.description()))));
        return text.append("<frage>")
                .append(escape(question))
                .append("</frage>")
                .toString();
    }

    static String repair(String question, Evidence evidence, Draft bad, List<String> problems) {
        return evidence(question, evidence, History.EMPTY)
                + "\n<entwurf>" + escape(bad.text()) + "</entwurf>\n<fehler>\n"
                + problems.stream().map(problem -> "- " + escape(problem)).collect(Collectors.joining("\n"))
                + "\n</fehler>";
    }

    /** @param draft the draft as the JSON the model has written, with its refusal or its wish */
    static String reflect(String question, Evidence evidence, String draft) {
        return evidence(question, evidence, History.EMPTY) + "\n<entwurf>" + escape(draft) + "</entwurf>";
    }

    static String conversation(History history) {
        if (history.isEmpty()) {
            return "";
        }
        var text = new StringBuilder("<gespraech>\n");
        if (!history.summary().isBlank()) {
            text.append("Bisher: ").append(escape(history.summary())).append('\n');
        }
        history.messages()
                .forEach(message -> text.append(
                                switch (message.role()) {
                                    case CUSTOMER -> "Kunde: ";
                                    case ASSISTANT -> "Assistent: ";
                                })
                        .append(escape(message.text()))
                        .append('\n'));
        return text.append("</gespraech>\n").toString();
    }

    /** Whoever writes a document or a question must not be able to end the tag it stands in. */
    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
