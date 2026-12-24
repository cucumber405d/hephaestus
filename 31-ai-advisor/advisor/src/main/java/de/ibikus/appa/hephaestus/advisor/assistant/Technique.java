package de.ibikus.appa.hephaestus.advisor.assistant;

/** Ways of prompting that are said to make answers better. Each costs time; the evaluation decides whether it pays. */
public enum Technique {
    /** The model sees three finished answers first. */
    FEW_SHOT,
    /** It writes down its reasons before it answers (chain of thought). */
    REASONING,
    /** It reads its own answer once more and improves it. */
    REFLECTION,
    /** It answers three times, and what most answers agree on wins (self-consistency). */
    VOTING
}
