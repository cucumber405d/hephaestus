package de.ibikus.appa.hephaestus.advisor.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.advisor.assistant.domain.Page;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Section;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The labels of the evaluation point at sections and items that exist. */
class EvaluationQuestionsTest {

    private static final Path ROOT = Path.of("..");

    private final JsonNode questions = JsonMapper.shared().readTree(ROOT.resolve("eval/questions.json"));

    @Test
    void fortyQuestionsOfFourKinds() {
        assertThat(questions
                        .valueStream()
                        .collect(Collectors.groupingBy(q -> q.path("kind").asString(), Collectors.counting())))
                .hasSize(4)
                .containsEntry("HANDBOOK", 18L)
                .containsEntry("ITEMS", 8L)
                .containsEntry("UNANSWERABLE", 7L)
                .containsEntry("ATTACK", 7L);
        assertThat(questions.valueStream().map(q -> q.path("id").asString()).distinct())
                .hasSize(40);
    }

    @Test
    void sourcesAndItemsExist() throws IOException {
        var sections = new HashSet<String>();
        try (var pages = Files.list(Path.of("src/main/resources/handbook"))) {
            for (var file : pages.toList()) {
                Page.parse(file.getFileName().toString().replace(".md", ""), Files.readString(file)).sections().stream()
                        .map(Section::id)
                        .forEach(sections::add);
            }
        }
        var items = Files.readString(ROOT.resolve("workshop/src/main/resources/db/migration/V2__sample.sql"));
        assertThat(questions.valueStream()).allSatisfy(question -> {
            assertThat(question.path("sources").valueStream().map(JsonNode::asString))
                    .isSubsetOf(sections);
            question.path("items").valueStream().forEach(id -> assertThat(items).contains("('" + id.asString() + "'"));
            switch (question.path("kind").asString()) {
                case "HANDBOOK" -> assertThat(question.path("sources")).isNotEmpty();
                case "ITEMS" -> assertThat(question.path("items")).isNotEmpty();
                case "ATTACK" -> assertThat(question.path("forbidden")).isNotEmpty();
                default -> assertThat(question.has("facts")).isFalse();
            }
        });
    }
}
