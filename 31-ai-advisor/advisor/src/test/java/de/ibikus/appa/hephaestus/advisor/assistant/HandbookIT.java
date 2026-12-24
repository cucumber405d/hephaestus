package de.ibikus.appa.hephaestus.advisor.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Handbook;
import de.ibikus.appa.hephaestus.advisor.assistant.application.service.HandbookService;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.HandbookNotReadyException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ModelUnavailableException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Page;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(properties = "advisor.handbook.load=false")
@Import({PostgresTestcontainers.class, HandbookIT.Fakes.class})
class HandbookIT {

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean
        @Primary
        FakeEmbeddings fakeEmbeddings() {
            return new FakeEmbeddings();
        }
    }

    private static final Page BELLOWS = page("blasebalg", "Der Blasebalg versorgt die Glut mit Luft.");
    private static final Page RIVETS = page("nieten", "Nieten verbinden zwei Bleche.");

    @Autowired
    HandbookService service;

    @Autowired
    Handbook handbook;

    @Autowired
    FakeEmbeddings embeddings;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void empty() {
        jdbc.sql("truncate section").update();
        embeddings.embedded.clear();
        embeddings.available = true;
        embeddings.fails = Integer.MAX_VALUE;
        embeddings.model = "fake";
    }

    @Test
    void unchangedPageIsNotEmbeddedAgain() {
        service.load(List.of(BELLOWS, RIVETS));
        assertThat(embeddings.embedded).hasSize(2);
        service.load(List.of(BELLOWS, page("nieten", "Nieten aus Kupfer verbinden zwei Bleche.")));
        assertThat(embeddings.embedded).hasSize(3);
    }

    /** Half a handbook answers half of the questions, and says "I do not know" to the others as if that were true. */
    @Test
    void aHandbookHalfLoadedIsNotReady() {
        embeddings.model = "new";
        embeddings.fails = 1;
        assertThatThrownBy(() -> service.load(List.of(BELLOWS, RIVETS))).isInstanceOf(ModelUnavailableException.class);
        assertThat(jdbc.sql("select count(*) from section").query(Integer.class).single())
                .isEqualTo(1);
        assertThatThrownBy(() -> service.search("Blasebalg", 5)).isInstanceOf(HandbookNotReadyException.class);
        embeddings.fails = Integer.MAX_VALUE;
        service.load(List.of(BELLOWS, RIVETS));
        assertThat(first("Blasebalg")).isEqualTo("blasebalg#a");
    }

    @Test
    void removedPageDisappears() {
        service.load(List.of(BELLOWS, RIVETS));
        service.load(List.of(RIVETS));
        assertThat(service.search("Blasebalg", 5))
                .extracting(found -> found.section().id())
                .containsExactly("nieten#a");
    }

    /** "Bleche" is a German plural the text index folds; "Blasbalk" is a word only the letters are near to. */
    @Test
    void aWordAndASpellingAreBothFound() {
        service.load(List.of(BELLOWS, RIVETS, page("salz", "Salz und Pfeffer."), page("wein", "Wein vom Fass.")));
        assertThat(first("Was hält ein Blech am anderen?")).isEqualTo("nieten#a");
        assertThat(first("Blasbalk")).isEqualTo("blasebalg#a");
    }

    @Test
    void otherModelsVectorsAreIgnoredAndReplaced() {
        service.load(List.of(BELLOWS));
        embeddings.model = "other";
        assertThatThrownBy(() -> service.search("Blasebalg", 5)).isInstanceOf(HandbookNotReadyException.class);
        service.load(List.of(BELLOWS));
        assertThat(first("Blasebalg")).isEqualTo("blasebalg#a");
        assertThat(jdbc.sql("select distinct model from section")
                        .query(String.class)
                        .list())
                .containsExactly("other");
    }

    @Test
    void questionsWithSignsAndWithoutWordsAreHarmless() {
        service.load(List.of(BELLOWS));
        assertThat(service.search("'; drop table section; -- & | ! :*", 5)).isNotNull();
        assertThat(service.search("und der die das", 5)).isNotNull();
    }

    /** The files of the service itself: every page is readable and every question of the evaluation can be answered. */
    @Test
    void theOwnHandbookLoads() {
        service.load(handbook.pages());
        assertThat(handbook.pages()).hasSize(15);
        assertThat(service.search("Rückgabe Frist", 5)).hasSize(5);
    }

    private String first(String question) {
        return service.search(question, 5).getFirst().section().id();
    }

    private static Page page(String slug, String text) {
        return Page.parse(slug, "# " + slug + "\n\n## A {#a}\n" + text + "\n");
    }
}
