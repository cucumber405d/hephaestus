package de.ibikus.appa.hephaestus.modernjava.patterns.ai.supervisor;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.Model;

/**
 * A critic reads what the worker has written, and nothing leaves without the critic's consent. The rounds are counted:
 * two models can go on being dissatisfied with each other for as long as somebody pays.
 */
public final class Supervisor {

    /** @param remark what the critic still objects to; empty when the text is approved */
    public record Reviewed(String text, boolean approved, String remark) {}

    private final Model worker;
    private final Model critic;
    private final int maxRounds;

    public Supervisor(Model worker, Model critic, int maxRounds) {
        if (maxRounds < 1) {
            throw new IllegalArgumentException("At least one round: " + maxRounds);
        }
        this.worker = worker;
        this.critic = critic;
        this.maxRounds = maxRounds;
    }

    // tag::have[]
    /** An unapproved result is a case for a human, not an answer. */
    public Reviewed haveWritten(String task) {
        var text = worker.answer("Task: " + task);
        for (int round = 1; ; round++) {
            var verdict = critic.answer("Task: " + task + "\nText: " + text + "\nSay OK or what is wrong:")
                    .strip();
            if (verdict.equals("OK")) {
                return new Reviewed(text, true, "");
            }
            if (round == maxRounds) {
                return new Reviewed(text, false, verdict);
            }
            text = worker.answer("Task: " + task + "\nYour text: " + text + "\nRemark: " + verdict);
        }
    }
    // end::have[]
}
