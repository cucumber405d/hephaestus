package de.ibikus.appa.hephaestus.modernjava.patterns.blackboard;

/** Knows one thing. Looks at the board only: no expert knows that there are others. */
public interface Expert {

    /** There is enough on the board for this expert, and the contribution is not there yet. */
    boolean canHelp(Board board);

    void help(Board board);
}
