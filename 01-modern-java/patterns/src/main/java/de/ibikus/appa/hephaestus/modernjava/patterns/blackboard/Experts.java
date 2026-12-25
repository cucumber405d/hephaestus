package de.ibikus.appa.hephaestus.modernjava.patterns.blackboard;

import de.ibikus.appa.hephaestus.modernjava.patterns.blackboard.Fact.Effort;
import de.ibikus.appa.hephaestus.modernjava.patterns.blackboard.Fact.Hardening;
import de.ibikus.appa.hephaestus.modernjava.patterns.blackboard.Fact.Purpose;
import de.ibikus.appa.hephaestus.modernjava.patterns.blackboard.Fact.Steel;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** Three experts of the workshop. The numbers are plausible, not a recipe. */
public final class Experts {

    private static final Map<String, String> STEEL_FOR = Map.of("knife", "C60", "hammer", "C45");
    private static final Map<String, Integer> CELSIUS_FOR = Map.of("C60", 820, "C45", 840);

    private Experts() {}

    public static Expert steel() {
        return expert(
                Steel.class,
                board -> board.find(Purpose.class)
                        .map(purpose -> STEEL_FOR.get(purpose.product()))
                        .map(Steel::new));
    }

    public static Expert hardening() {
        return expert(
                Hardening.class,
                board -> board.find(Steel.class)
                        .map(steel -> CELSIUS_FOR.get(steel.grade()))
                        .map(Hardening::new));
    }

    /** Needs what two others have found out. */
    public static Expert effort() {
        return expert(
                Effort.class,
                board -> board.find(Steel.class)
                        .flatMap(steel -> board.find(Hardening.class))
                        .map(hardening -> new Effort(hardening.celsius() > 830 ? 4 : 3)));
    }

    private static Expert expert(Class<? extends Fact> contribution, Function<Board, Optional<? extends Fact>> idea) {
        return new Expert() {
            @Override
            public boolean canHelp(Board board) {
                return !board.has(contribution) && idea.apply(board).isPresent();
            }

            @Override
            public void help(Board board) {
                idea.apply(board).ifPresent(board::write);
            }
        };
    }
}
