package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** A page of the handbook, cut at its headings: one heading is one thought, and that is what a question is about. */
public record Page(String slug, String source, List<Section> sections) {

    /** A longer section is cut at paragraphs: a vector of a long text is near to everything and to nothing. */
    static final int MAX_SECTION = 1_500;

    private static final Pattern HEADING = Pattern.compile("## (.+?) \\{#([a-z0-9-]+)}");

    public static Page parse(String slug, String markdown) {
        var source = markdown.replace("\r\n", "\n").strip();
        var parts = source.split("(?m)^(?=## )");
        var page = parts[0].strip().replaceFirst("^# ", "");
        var sections = new ArrayList<Section>();
        for (int i = 1; i < parts.length; i++) {
            var lines = parts[i].split("\n", 2);
            var heading = HEADING.matcher(lines[0].strip());
            if (!heading.matches()) {
                throw new IllegalArgumentException("Heading without {#anchor} on page " + slug + ": " + lines[0]);
            }
            var pieces = pieces(lines.length > 1 ? lines[1].strip() : "");
            for (int n = 0; n < pieces.size(); n++) {
                var id = slug + "#" + heading.group(2) + (n == 0 ? "" : "-" + (n + 1));
                sections.add(new Section(id, page + ": " + heading.group(1), pieces.get(n)));
            }
        }
        return new Page(slug, source, List.copyOf(sections));
    }

    private static List<String> pieces(String text) {
        var pieces = new ArrayList<String>();
        var piece = new StringBuilder();
        for (var paragraph : text.split("\n\n+")) {
            if (!piece.isEmpty() && piece.length() + 2 + paragraph.length() > MAX_SECTION) {
                pieces.add(piece.toString());
                piece.setLength(0);
            }
            piece.append(piece.isEmpty() ? "" : "\n\n").append(paragraph);
        }
        pieces.add(piece.toString());
        return pieces;
    }
}
