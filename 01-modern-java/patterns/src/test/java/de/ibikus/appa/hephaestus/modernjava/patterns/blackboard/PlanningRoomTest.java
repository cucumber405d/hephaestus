package de.ibikus.appa.hephaestus.modernjava.patterns.blackboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.modernjava.patterns.blackboard.Fact.Effort;
import de.ibikus.appa.hephaestus.modernjava.patterns.blackboard.Fact.Hardening;
import de.ibikus.appa.hephaestus.modernjava.patterns.blackboard.Fact.Purpose;
import de.ibikus.appa.hephaestus.modernjava.patterns.blackboard.Fact.Steel;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlanningRoomTest {

    private final Expert steel = Experts.steel();
    private final Expert hardening = Experts.hardening();
    private final Expert effort = Experts.effort();

    private static Board boardFor(String purpose) {
        var board = new Board();
        board.write(new Purpose(purpose));
        return board;
    }

    /** Nobody wrote down who goes first: the content of the board decides. */
    @Test
    void theOrderOfTheExpertsDoesNotMatter() {
        for (var experts : List.of(
                List.of(steel, hardening, effort),
                List.of(steel, effort, hardening),
                List.of(hardening, steel, effort),
                List.of(hardening, effort, steel),
                List.of(effort, steel, hardening),
                List.of(effort, hardening, steel))) {
            var board = boardFor("knife");

            new PlanningRoom(experts).work(board);

            assertThat(board.find(Steel.class)).contains(new Steel("C60"));
            assertThat(board.find(Hardening.class)).contains(new Hardening(820));
            assertThat(board.find(Effort.class)).contains(new Effort(3));
        }
    }

    @Test
    void withoutAnExpertTheRestStillDoWhatTheyCan() {
        var board = boardFor("hammer");

        new PlanningRoom(List.of(effort, steel)).work(board);

        assertThat(board.find(Steel.class)).contains(new Steel("C45"));
        assertThat(board.find(Hardening.class)).isEmpty();
        assertThat(board.find(Effort.class)).isEmpty();
    }

    @Test
    void aFactSomebodyElseWroteIsUsedLikeAnyOther() {
        var board = boardFor("knife");
        board.write(new Steel("C45")); // the customer insists

        new PlanningRoom(List.of(steel, hardening, effort)).work(board);

        assertThat(board.find(Steel.class)).contains(new Steel("C45"));
        assertThat(board.find(Hardening.class)).contains(new Hardening(840));
    }

    @Test
    void aTaskNobodyUnderstandsEndsWithAnUnchangedBoard() {
        var board = boardFor("spaceship");

        new PlanningRoom(List.of(steel, hardening, effort)).work(board);

        assertThat(board.size()).isEqualTo(1);
    }

    @Test
    void aFactIsWrittenOnce() {
        var board = boardFor("knife");

        assertThatThrownBy(() -> board.write(new Purpose("hammer"))).isInstanceOf(IllegalStateException.class);
        assertThat(board.find(Purpose.class)).contains(new Purpose("knife"));
    }

    @Test
    void anExpertWhoPromisesAndWritesNothingIsNoticed() {
        Expert idler = new Expert() {
            @Override
            public boolean canHelp(Board board) {
                return true;
            }

            @Override
            public void help(Board board) {}
        };

        assertThatThrownBy(() -> new PlanningRoom(List.of(idler)).work(boardFor("knife")))
                .isInstanceOf(IllegalStateException.class);
    }
}
