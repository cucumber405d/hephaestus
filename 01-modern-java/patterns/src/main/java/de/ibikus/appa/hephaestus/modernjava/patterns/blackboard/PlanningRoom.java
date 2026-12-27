package de.ibikus.appa.hephaestus.modernjava.patterns.blackboard;

import java.util.List;
import java.util.Optional;

/**
 * The control of the blackboard: asks who can help now and lets that expert write, until nobody can. The way to the
 * answer is not programmed anywhere, it follows from the board. That is the strength of the pattern and its price:
 * nobody can say beforehand how the answer will come about, or whether it will be complete.
 */
public final class PlanningRoom {

    private final List<Expert> experts;

    public PlanningRoom(List<Expert> experts) {
        this.experts = List.copyOf(experts);
    }

    public void work(Board board) {
        for (var next = whoCanHelp(board); next.isPresent(); next = whoCanHelp(board)) {
            int before = board.size();
            next.get().help(board);
            if (board.size() == before) {
                throw new IllegalStateException("The expert promised to help and wrote nothing");
            }
        }
    }

    private Optional<Expert> whoCanHelp(Board board) {
        return experts.stream().filter(expert -> expert.canHelp(board)).findFirst();
    }
}
