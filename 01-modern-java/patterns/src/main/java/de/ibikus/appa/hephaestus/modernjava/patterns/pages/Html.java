package de.ibikus.appa.hephaestus.modernjava.patterns.pages;

/** Finished markup. The type keeps it apart from ordinary text, which still has to be escaped. */
public record Html(String markup) {}
