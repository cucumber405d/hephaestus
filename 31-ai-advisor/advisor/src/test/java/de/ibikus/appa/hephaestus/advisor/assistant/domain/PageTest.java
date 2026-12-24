package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PageTest {

    @Test
    void splitsByHeadingsAndKeepsIds() {
        var page = Page.parse("rueckgabe", """
                # Rückgabe

                ## Frist {#frist}
                30 Tage.

                ## Zustand {#zustand}
                Unbenutzt.
                Sauber.
                """);
        assertThat(page.sections())
                .containsExactly(
                        new Section("rueckgabe#frist", "Rückgabe: Frist", "30 Tage."),
                        new Section("rueckgabe#zustand", "Rückgabe: Zustand", "Unbenutzt.\nSauber."));
    }

    @Test
    void windowsLineEndsChangeNothing() {
        var text = "# A\n\n## B {#b}\nEins.\n\nZwei.\n";
        assertThat(Page.parse("a", text.replace("\n", "\r\n"))).isEqualTo(Page.parse("a", text));
    }

    @Test
    void longSectionIsSplitAtParagraphs() {
        var paragraph = "Wort ".repeat(140).trim();
        var page = Page.parse("a", "# A\n\n## B {#b}\n" + String.join("\n\n", paragraph, paragraph, paragraph));
        assertThat(page.sections()).extracting(Section::id).containsExactly("a#b", "a#b-2");
        assertThat(page.sections())
                .allSatisfy(section -> assertThat(section.text().length()).isLessThanOrEqualTo(Page.MAX_SECTION));
    }

    @Test
    void headingWithoutAnAnchorIsAMistakeOfTheAuthor() {
        assertThatThrownBy(() -> Page.parse("a", "# A\n\n## B\nText"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("## B");
    }
}
