package de.ibikus.appa.hephaestus.polyglot.search.adapter.out.opensearch;

import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ItemIndex;
import de.ibikus.appa.hephaestus.polyglot.search.domain.IndexUnavailableException;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemChange;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemChecksum;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemDocument;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchResult;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Repository;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The requests are the ones of the OpenSearch documentation; each can be pasted into curl. */
@Repository
class OpenSearchItemIndex implements ItemIndex {

    private static final MediaType NDJSON = MediaType.parseMediaType("application/x-ndjson");
    private static final int PAGE = 5_000;

    private final RestClient http;
    private final JsonMapper json;

    OpenSearchItemIndex(RestClient.Builder http, JsonMapper json, @Value("${search.opensearch-url}") String url) {
        this.http = http.baseUrl(url).build();
        this.json = json;
    }

    @Override
    public void create(String index) {
        send(HttpMethod.DELETE, "/" + index + "?ignore_unavailable=true", null, null);
        send(HttpMethod.PUT, "/" + index, resource("opensearch/items-index.json"), MediaType.APPLICATION_JSON);
    }

    @Override
    public Optional<String> live() {
        for (var alias : send(HttpMethod.GET, "/_cat/aliases/" + ALIAS + "?format=json", null, null)) {
            return Optional.of(alias.path("index").asString());
        }
        return Optional.empty();
    }

    @Override
    public void makeLive(String index) {
        // tag::make-live[]
        // What was written in the last second would not be found yet: the readers would see a gap
        send(HttpMethod.POST, "/" + index + "/_refresh", null, null);
        var actions = new ArrayList<Map<String, Object>>();
        live().ifPresent(old -> actions.add(Map.of("remove", Map.of("index", old, "alias", ALIAS))));
        actions.add(Map.of("add", Map.of("index", index, "alias", ALIAS)));
        // OpenSearch applies the actions together: no reader sees both indexes or none
        send(HttpMethod.POST, "/_aliases", Map.of("actions", actions));
        // end::make-live[]
    }

    @Override
    public void apply(String index, List<ItemChange> changes) {
        if (changes.isEmpty()) {
            return;
        }
        var body = new ByteArrayOutputStream();
        for (var change : changes) {
            switch (change) {
                case ItemChange.Upsert(var document) -> {
                    line(
                            body,
                            Map.of(
                                    "index",
                                    Map.of(
                                            "_index",
                                            index,
                                            "_id",
                                            document.id().toString(),
                                            "version",
                                            document.version(),
                                            "version_type",
                                            "external")));
                    line(body, source(document));
                }
                case ItemChange.Delete(var id) ->
                    line(body, Map.of("delete", Map.of("_index", index, "_id", id.toString())));
            }
        }
        var answer = send(HttpMethod.POST, "/_bulk", body.toByteArray(), NDJSON);
        if (answer.path("errors").asBoolean()) {
            answer.path("items").forEach(OpenSearchItemIndex::check);
        }
    }

    /** The bulk request itself answers 200; what happened to a change stands in its own entry. */
    private static void check(JsonNode item) {
        for (var result : item) {
            var error = result.path("error");
            // Not newer than the document: a repeated or late event, exactly what the external version is for
            if (!error.isMissingNode()
                    && !"version_conflict_engine_exception"
                            .equals(error.path("type").asString())) {
                throw new IndexUnavailableException(
                        "Change of " + result.path("_id").asString() + " refused: " + error);
            }
        }
    }

    @Override
    public void deleteAllExcept(String index) {
        for (var found : send(HttpMethod.GET, "/_cat/indices/" + ALIAS + "-*?format=json&h=index", null, null)) {
            var name = found.path("index").asString();
            if (!name.equals(index)) {
                send(HttpMethod.DELETE, "/" + name + "?ignore_unavailable=true", null, null);
            }
        }
    }

    @Override
    public SearchResult search(SearchQuery query) {
        var request = new LinkedHashMap<String, Object>();
        request.put("size", query.limit());
        request.put("track_total_hits", true);
        request.put("_source", List.of("name", "category"));
        request.put("query", matching(query.text()));
        request.put("aggs", Map.of("categories", Map.of("terms", Map.of("field", "category"))));
        if (query.category() != null) {
            // After the aggregation: the facets still count the other categories
            request.put("post_filter", Map.of("term", Map.of("category", query.category())));
        }
        var answer = send(HttpMethod.POST, "/" + ALIAS + "/_search", request);

        var facets = new LinkedHashMap<String, Long>();
        for (var bucket : answer.path("aggregations").path("categories").path("buckets")) {
            facets.put(bucket.path("key").asString(), bucket.path("doc_count").asLong());
        }
        var hits = new ArrayList<SearchResult.Hit>();
        for (var hit : answer.path("hits").path("hits")) {
            hits.add(new SearchResult.Hit(
                    UUID.fromString(hit.path("_id").asString()),
                    hit.path("_source").path("name").asString(),
                    hit.path("_source").path("category").asString(),
                    hit.path("_score").asDouble()));
        }
        return new SearchResult(answer.path("hits").path("total").path("value").asLong(), facets, hits);
    }

    /**
     * Every word has to occur, in the name or in the description (cross_fields), or, for less score, in one of them
     * with a typo (AUTO: one wrong letter from three letters on, two from six on).
     */
    private static Map<String, Object> matching(String text) {
        var fields = List.of("name^3", "description");
        var words = Map.of("query", text, "fields", fields, "type", "cross_fields", "operator", "and", "boost", 5);
        var typos = Map.of("query", text, "fields", fields, "fuzziness", "AUTO", "operator", "and");
        return Map.of(
                "bool",
                Map.of(
                        "minimum_should_match",
                        1,
                        "should",
                        List.of(Map.of("multi_match", words), Map.of("multi_match", typos))));
    }

    @Override
    public String checksum() {
        // Without the refresh the last second of changes would be missing
        send(HttpMethod.POST, "/" + ALIAS + "/_refresh", null, null);
        var checksum = new ItemChecksum();
        String last = null;
        while (true) {
            var request = new LinkedHashMap<String, Object>();
            request.put("size", PAGE);
            request.put("_source", List.of("version"));
            request.put("sort", List.of(Map.of("id", "asc")));
            if (last != null) {
                request.put("search_after", List.of(last));
            }
            var hits = send(
                            HttpMethod.POST,
                            "/" + ALIAS + "/_search?filter_path=hits.hits._id,hits.hits._source",
                            request)
                    .path("hits")
                    .path("hits");
            if (hits.isEmpty()) {
                return checksum.value();
            }
            for (var hit : hits) {
                last = hit.path("_id").asString();
                checksum.add(
                        UUID.fromString(last),
                        hit.path("_source").path("version").asLong());
            }
        }
    }

    private static Map<String, Object> source(ItemDocument document) {
        var source = new LinkedHashMap<String, Object>();
        source.put("id", document.id().toString());
        source.put("name", document.name());
        if (document.description() != null) {
            source.put("description", document.description());
        }
        source.put("category", document.category());
        source.put("price_amount", document.priceAmount());
        source.put("price_currency", document.priceCurrency());
        source.put("version", document.version());
        return source;
    }

    private void line(ByteArrayOutputStream body, Object value) {
        body.writeBytes(json.writeValueAsBytes(value));
        body.write('\n');
    }

    private JsonNode send(HttpMethod method, String path, Object body) {
        return send(method, path, json.writeValueAsBytes(body), MediaType.APPLICATION_JSON);
    }

    /** Bytes, not a String: Spring would encode a String without a charset in the type as ISO 8859-1. */
    private JsonNode send(HttpMethod method, String path, byte @Nullable [] body, @Nullable MediaType type) {
        try {
            var request = http.method(method).uri(path);
            if (body != null && type != null) {
                request.contentType(type).body(body);
            }
            var answer = request.retrieve().body(byte[].class);
            return json.readTree(answer == null ? new byte[] {'{', '}'} : answer);
        } catch (HttpClientErrorException.NotFound e) {
            throw new IndexUnavailableException("OpenSearch has no index for " + path, e);
        } catch (HttpServerErrorException | ResourceAccessException e) {
            throw new IndexUnavailableException("OpenSearch does not answer " + path, e);
        }
    }

    private static byte[] resource(String path) {
        try {
            return new ClassPathResource(path).getContentAsByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
