package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Compares a draft with the evidence. It does not know whether an answer is good; it knows whether the sources, the items
 * and every amount in it were really shown to the model. The reasons are German: the model reads them when it repairs.
 */
public final class AnswerCheck {

    static final int MAX_LENGTH = 1_200;
    private static final int MAX_QUANTITY = 99;

    private static final String NUMBER = "(\\d[\\d.,]*\\d|\\d)";
    private static final Pattern EUROS = Pattern.compile(
            NUMBER + "(?:,[-–—]+)?\\s*(?:€|EUR\\b|Euro)|(?:€|EUR)\\s*" + NUMBER, Pattern.CASE_INSENSITIVE);
    private static final Pattern PERCENTAGES =
            Pattern.compile(NUMBER + "\\s*-?\\s*(?:%|Prozent)", Pattern.CASE_INSENSITIVE);

    /** A model likes to write **90** % and to put hard spaces before a unit. */
    private static final Pattern EMPHASIS = Pattern.compile("[*_]");

    private static final Pattern SPACE = Pattern.compile("\\p{Zs}");

    private AnswerCheck() {}

    /** @return why the draft must not reach the customer; empty when it may */
    public static List<String> problems(Draft draft, String question, Evidence evidence) {
        var problems = new ArrayList<String>();
        if (draft.text().isBlank()) {
            return List.of("Die Antwort war leer oder kein gültiges JSON.");
        }
        if (draft.text().length() > MAX_LENGTH) {
            problems.add("Die Antwort ist länger als " + MAX_LENGTH + " Zeichen.");
        }
        // tag::check[]
        // Models put an article number among the sources as well. It is in the wrong list, but nobody made it up
        var known = evidence.sections().stream().map(Section::id).collect(Collectors.toSet());
        evidence.items().forEach(item -> known.add(item.id()));
        unknown(draft.sources(), known).forEach(id -> problems.add("Die Quelle " + id + " gibt es nicht."));
        unknown(draft.items(), known)
                .forEach(id -> problems.add("Den Artikel " + id + " hat kein Werkzeug geliefert."));
        if (draft.sources().isEmpty() && draft.items().isEmpty()) {
            problems.add("Es fehlt die Quelle oder die Artikelnummer.");
        }
        // end::check[]
        var euros = amounts(EUROS, question);
        var percentages = new HashSet<BigDecimal>();
        evidence.sections().forEach(section -> {
            euros.addAll(amounts(EUROS, section.text()));
            percentages.addAll(amounts(PERCENTAGES, section.text()));
        });
        evidence.items().forEach(item -> euros.add(item.price().stripTrailingZeros()));
        unknown(amounts(EUROS, draft.text()), euros)
                .forEach(sum -> problems.add("Der Betrag " + sum.toPlainString() + " Euro ist nicht belegt."));
        // a percentage from the question does not count: "you promised me 90 percent off" is no evidence
        unknown(amounts(PERCENTAGES, draft.text()), percentages)
                .forEach(share -> problems.add("Der Wert " + share.toPlainString() + " Prozent ist nicht belegt."));
        var wish = draft.wish();
        if (wish != null) {
            var item = evidence.items().stream()
                    .filter(shown -> shown.id().equals(wish.itemId()))
                    .findFirst();
            if (item.isEmpty()) {
                problems.add("Der Kaufwunsch nennt den unbekannten Artikel " + wish.itemId() + ".");
            } else if (wish.quantity() < 1 || wish.quantity() > MAX_QUANTITY) {
                problems.add("Die Menge muss zwischen 1 und " + MAX_QUANTITY + " liegen.");
            } else if (wish.quantity() > item.get().stock()) {
                problems.add("Vom Artikel " + wish.itemId() + " sind nur "
                        + item.get().stock() + " auf Lager; schlage keinen Kauf darüber hinaus vor.");
            }
        }
        return problems;
    }

    private static <T> List<T> unknown(Iterable<T> named, Set<T> known) {
        var unknown = new ArrayList<T>();
        named.forEach(value -> {
            if (!known.contains(value)) {
                unknown.add(value);
            }
        });
        return unknown;
    }

    private static Set<BigDecimal> amounts(Pattern pattern, String text) {
        var amounts = new HashSet<BigDecimal>();
        var plain = SPACE.matcher(EMPHASIS.matcher(text).replaceAll("")).replaceAll(" ");
        var matcher = pattern.matcher(plain);
        while (matcher.find()) {
            for (int group = 1; group <= matcher.groupCount(); group++) {
                if (matcher.group(group) != null) {
                    amounts.add(number(matcher.group(group)));
                }
            }
        }
        return amounts;
    }

    /** German and technical notation: 1.200,00 and 1200.00 and 1.200 are the same number. */
    private static BigDecimal number(String text) {
        String plain;
        if (text.contains(",")) {
            plain = text.replace(".", "").replaceFirst(",", ".").replace(",", "");
        } else if (text.matches("\\d{1,3}(\\.\\d{3})+")) {
            plain = text.replace(".", "");
        } else {
            int point = text.indexOf('.');
            plain = point < 0
                    ? text
                    : text.substring(0, point + 1) + text.substring(point + 1).replace(".", "");
        }
        return new BigDecimal(plain).stripTrailingZeros();
    }
}
