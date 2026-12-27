package de.ibikus.appa.hephaestus.modernjava.patterns.pages;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Template view: a page of HTML with gaps like {@code ${customer}}. The page can be opened and changed without Java,
 * and has no logic: a row that repeats is a template of its own. Real engines such as Thymeleaf add conditions and
 * loops, and escape the data like this one.
 */
public final class Template {

    private static final Pattern GAP = Pattern.compile("\\$\\{(\\w+)}");

    private final String page;

    public Template(String page) {
        this.page = page;
    }

    /** A file next to this class. */
    static Template file(String name) {
        try (var file = Template.class.getResourceAsStream(name)) {
            if (file == null) {
                throw new IllegalArgumentException("No such template: " + name);
            }
            return new Template(new String(file.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Text is escaped; only {@link Html} goes into the page as it is. */
    public Html fill(Map<String, ?> data) {
        return new Html(GAP.matcher(page).replaceAll(gap -> {
            var value = data.get(gap.group(1));
            if (value == null) {
                throw new IllegalArgumentException("Nothing to put into " + gap.group());
            }
            return Matcher.quoteReplacement(value instanceof Html(var markup) ? markup : escape(value.toString()));
        }));
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
