package de.ibikus.appa.hephaestus.modernjava.patterns.visitor;

/** The classic form: one operation over all steps is one visitor class. */
public final class MinutesVisitor implements WorkStep.Visitor<Integer> {

    @Override
    public Integer visit(WorkStep.Forging step) {
        return step.heats() * 20;
    }

    @Override
    public Integer visit(WorkStep.Quenching step) {
        return 15;
    }

    @Override
    public Integer visit(WorkStep.Engraving step) {
        return step.text().length() * 2;
    }
}
