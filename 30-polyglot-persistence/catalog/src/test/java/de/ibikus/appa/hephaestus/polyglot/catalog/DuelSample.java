package de.ibikus.appa.hephaestus.polyglot.catalog;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The labelled queries of ../duel on the sample of the generator; catalog and search are judged by the same rule. */
public final class DuelSample {

    private static final JsonMapper JSON = new JsonMapper();
    private static final int PLACES = 5;

    private DuelSample() {}

    public static List<JsonNode> items() throws IOException {
        var items = new ArrayList<JsonNode>();
        for (var line : Files.readAllLines(Path.of("../duel/sample.ndjson"))) {
            items.add(JSON.readTree(line));
        }
        return items;
    }

    /**
     * Asks every query and tells which ones were answered right, by "kind: text".
     *
     * @param search query text and category to the ids found, best first
     */
    public static Map<String, Boolean> judge(BiFunction<String, @Nullable String, List<String>> search)
            throws IOException {
        var items = items();
        var verdicts = new LinkedHashMap<String, Boolean>();
        for (var query : JSON.readTree(Path.of("../duel/queries.json").toFile()).path("queries")) {
            var category = query.path("category").asString(null);
            var right = items.stream()
                    .filter(item -> matches(query, "name", item)
                            && matches(query, "description", item)
                            && (category == null
                                    || category.equals(item.path("category").asString())))
                    .map(item -> item.path("id").asString())
                    .toList();
            var found = search.apply(query.path("q").asString(), category);
            int places = Math.min(PLACES, right.size());
            boolean ok = places > 0 && found.size() >= places && right.containsAll(found.subList(0, places));
            verdicts.put(query.path("kind").asString() + ": " + query.path("q").asString(), ok);
        }
        return verdicts;
    }

    private static boolean matches(JsonNode query, String field, JsonNode item) {
        return !query.has(field)
                || Pattern.compile(query.path(field).asString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                        .matcher(item.path(field).asString())
                        .find();
    }
}
