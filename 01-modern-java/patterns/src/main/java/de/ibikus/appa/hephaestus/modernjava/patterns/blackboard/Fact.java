package de.ibikus.appa.hephaestus.modernjava.patterns.blackboard;

/** What can stand on the board: the task and the parts of the answer. */
public sealed interface Fact {

    record Purpose(String product) implements Fact {}

    record Steel(String grade) implements Fact {}

    record Hardening(int celsius) implements Fact {}

    record Effort(int hours) implements Fact {}
}
