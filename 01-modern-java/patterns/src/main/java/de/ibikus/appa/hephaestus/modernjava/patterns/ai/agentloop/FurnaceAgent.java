package de.ibikus.appa.hephaestus.modernjava.patterns.ai.agentloop;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.Model;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Sense, think, act, and again. The model only chooses the next action. The code measures, knows when the goal is
 * reached, refuses what would harm the furnace and ends the loop after a fixed number of steps.
 */
public final class FurnaceAgent {

    /** @param steps what was done, in order; a refused action is named as such */
    public record Outcome(boolean reached, int celsius, List<String> steps) {}

    private final Model model;
    private final Furnace furnace;
    private final int hottest;
    private final int maxSteps;

    public FurnaceAgent(Model model, Furnace furnace, int hottest, int maxSteps) {
        this.model = model;
        this.furnace = furnace;
        this.hottest = hottest;
        this.maxSteps = maxSteps;
    }

    // tag::pursue[]
    public Outcome pursue(Goal goal) {
        var steps = new ArrayList<String>();
        int celsius = furnace.celsius();
        while (!goal.reachedAt(celsius) && steps.size() < maxSteps) {
            var wish = model.answer("Goal: %d to %d degrees\nNow: %d degrees\nDone: %s\nHEAT, COOL or WAIT?"
                    .formatted(goal.from(), goal.to(), celsius, steps));
            steps.add(act(wish.strip().toUpperCase(Locale.ROOT), celsius));
            celsius = furnace.celsius();
        }
        return new Outcome(goal.reachedAt(celsius), celsius, List.copyOf(steps));
    }
    // end::pursue[]

    private String act(String wish, int celsius) {
        switch (wish) {
            case "HEAT" -> {
                if (celsius >= hottest) {
                    return "HEAT refused";
                }
                furnace.heat();
            }
            case "COOL" -> furnace.cool();
            default -> {
                return "WAIT"; // whatever else the model says moves nothing
            }
        }
        return wish;
    }
}
