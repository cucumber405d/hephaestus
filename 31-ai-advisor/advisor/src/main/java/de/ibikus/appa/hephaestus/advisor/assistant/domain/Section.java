package de.ibikus.appa.hephaestus.advisor.assistant.domain;

/** A part of the handbook a model can be shown and an answer can name; the id reads {@code page#anchor}. */
public record Section(String id, String title, String text) {}
