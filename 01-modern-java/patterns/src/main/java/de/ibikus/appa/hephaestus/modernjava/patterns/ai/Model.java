package de.ibikus.appa.hephaestus.modernjava.patterns.ai;

/**
 * A language model: text in, text out. The examples of this package show what the code around a model does, so their
 * tests answer from a script. They prove the flow of control and say nothing about the quality of real answers; for
 * that a real model has to be measured, as 31-ai-advisor does.
 */
@FunctionalInterface
public interface Model {

    String answer(String prompt);
}
