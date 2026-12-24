package de.ibikus.appa.hephaestus.modernjava.patterns.visitor;

/**
 * A step of a work order. {@code accept} and {@link Visitor} are the classic double dispatch; {@link WorkPlan} does
 * without both, because the interface is sealed.
 */
public sealed interface WorkStep {

    <R> R accept(Visitor<R> visitor);

    record Forging(int heats) implements WorkStep {
        @Override
        public <R> R accept(Visitor<R> visitor) {
            return visitor.visit(this);
        }
    }

    record Quenching(String medium) implements WorkStep {
        @Override
        public <R> R accept(Visitor<R> visitor) {
            return visitor.visit(this);
        }
    }

    record Engraving(String text) implements WorkStep {
        @Override
        public <R> R accept(Visitor<R> visitor) {
            return visitor.visit(this);
        }
    }

    interface Visitor<R> {
        R visit(Forging step);

        R visit(Quenching step);

        R visit(Engraving step);
    }
}
