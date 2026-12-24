package de.ibikus.appa.hephaestus.modernjava.patterns.visitor;

import de.ibikus.appa.hephaestus.modernjava.patterns.visitor.WorkStep.Engraving;
import de.ibikus.appa.hephaestus.modernjava.patterns.visitor.WorkStep.Forging;
import de.ibikus.appa.hephaestus.modernjava.patterns.visitor.WorkStep.Quenching;

/** The modern form: one operation over all steps is one method; the steps need no {@code accept}. */
public final class WorkPlan {

    private WorkPlan() {}

    // tag::switch[]
    public static int minutes(WorkStep step) {
        return switch (step) {
            case Forging(var heats) -> heats * 20;
            case Quenching _ -> 15;
            case Engraving(var text) -> text.length() * 2;
        };
    }
    // end::switch[]
}
