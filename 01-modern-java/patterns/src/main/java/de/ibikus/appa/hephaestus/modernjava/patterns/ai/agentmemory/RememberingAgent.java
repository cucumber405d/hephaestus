package de.ibikus.appa.hephaestus.modernjava.patterns.ai.agentmemory;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.Model;

/** Keeps no state of its own: what it knows about a customer comes from the memory, session after session. */
public final class RememberingAgent {

    private static final int RECALLED = 3;

    private final Model model;
    private final LongTermMemory memory;

    public RememberingAgent(Model model, LongTermMemory memory) {
        this.model = model;
        this.memory = memory;
    }

    public String answer(String customer, String question) {
        return model.answer("Known: " + memory.recall(customer, question, RECALLED) + "\nQuestion: " + question);
    }

    /** At the end the model says what is worth keeping, one 'topic: fact' a line. Everything else is forgotten. */
    public void endSession(String customer, String conversation) {
        model.answer("What should we remember? One 'topic: fact' a line.\n" + conversation)
                .lines()
                .map(line -> line.split(":", 2))
                .filter(sides -> sides.length == 2)
                .forEach(sides -> memory.remember(customer, sides[0].strip(), sides[1].strip()));
    }
}
