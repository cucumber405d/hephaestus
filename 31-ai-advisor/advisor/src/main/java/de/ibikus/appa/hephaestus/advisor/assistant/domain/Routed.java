package de.ibikus.appa.hephaestus.advisor.assistant.domain;

/** @param query the question as it reads without the conversation around it: "And what does it cost?" finds nothing */
public record Routed(Route route, String query) {}
