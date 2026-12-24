package de.ibikus.appa.hephaestus.advisor.assistant.domain;

/** What the model has returned and what it has cost. */
public record Reply<T>(T value, int tokens) {}
