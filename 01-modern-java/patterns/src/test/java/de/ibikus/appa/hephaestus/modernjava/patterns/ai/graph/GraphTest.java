package de.ibikus.appa.hephaestus.modernjava.patterns.ai.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.ScriptedModel;
import de.ibikus.appa.hephaestus.modernjava.patterns.ai.graph.Graph.Checkpoint;
import de.ibikus.appa.hephaestus.modernjava.patterns.ai.graph.Graph.Node;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/** An offer: the model writes it, the code checks it for a price and sends it back, then it is sent. */
class GraphTest {

    private record Offer(String text, List<String> path) {

        Offer after(String step, String newText) {
            var longer = new ArrayList<>(path);
            longer.add(step);
            return new Offer(newText, List.copyOf(longer));
        }
    }

    private static final Checkpoint<Offer> START = new Checkpoint<>("write", new Offer("", List.of()));

    private final List<Checkpoint<Offer>> journal = new ArrayList<>();
    private final AtomicBoolean postIsOpen = new AtomicBoolean(true);

    private Graph<Offer> graph(ScriptedModel model, int maxSteps) {
        return new Graph<>(
                List.of(
                        new Node<>("write", offer -> offer.after("write", model.answer("Offer")), offer -> "check"),
                        new Node<>(
                                "check",
                                offer -> offer.after("check", offer.text()),
                                offer -> offer.text().contains("euros") ? "send" : "write"),
                        new Node<>("send", this::send, offer -> Graph.END)),
                maxSteps);
    }

    private Offer send(Offer offer) {
        if (!postIsOpen.get()) {
            throw new IllegalStateException("The post is closed");
        }
        return offer.after("send", offer.text());
    }

    @Test
    void theEdgeDecidesByTheStateAndMayGoBack() {
        var model = ScriptedModel.saying("An axe", "An axe for 90 euros");

        var offer = graph(model, 10).run(START, journal::add);

        assertThat(offer.text()).isEqualTo("An axe for 90 euros");
        assertThat(offer.path()).containsExactly("write", "check", "write", "check", "send");
        assertThat(journal).hasSize(5);
        assertThat(journal.getLast()).isEqualTo(new Checkpoint<>(Graph.END, offer));
    }

    @Test
    void aRunThatBrokeOffGoesOnWithoutAskingTheModelAgain() {
        var model = ScriptedModel.saying("An axe for 90 euros");
        postIsOpen.set(false);
        assertThatThrownBy(() -> graph(model, 10).run(START, journal::add)).hasMessage("The post is closed");

        postIsOpen.set(true);
        var offer = graph(model, 10).run(journal.getLast(), journal::add);

        assertThat(offer.path()).containsExactly("write", "check", "send");
        assertThat(model.prompts()).hasSize(1);
    }

    @Test
    void aCircleEndsAfterTheAllowedSteps() {
        var model = ScriptedModel.saying("An axe", "An axe", "An axe");

        assertThatThrownBy(() -> graph(model, 4).run(START, journal::add))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Still at 'write' after 4 steps");
        assertThat(journal).hasSize(4);
    }

    @Test
    void theLastAllowedStepMayBeTheEnd() {
        assertThat(graph(ScriptedModel.saying("1 euros"), 3)
                        .run(START, journal::add)
                        .path())
                .hasSize(3);
    }

    @Test
    void anEdgeToNowhereIsNamed() {
        var graph = new Graph<String>(List.of(new Node<>("write", text -> text, text -> "chekc")), 5);

        assertThatThrownBy(() -> graph.run(new Checkpoint<>("write", ""), step -> {}))
                .hasMessage("No node 'chekc'");
    }
}
