package de.ibikus.appa.hephaestus.modernjava.patterns.interpreter;

import java.math.BigDecimal;

/**
 * A search rule as a tree, one record per rule of the grammar (see {@link RuleParser}). In the classic form each class
 * has its own {@code interpret} method; here every operation over the tree is one {@code switch}, and the sealed
 * interface makes the compiler check that no kind of node is forgotten.
 */
public sealed interface Rule {

    record CategoryIs(String category) implements Rule {}

    record CheaperThan(BigDecimal limit) implements Rule {}

    record Not(Rule rule) implements Rule {}

    record And(Rule left, Rule right) implements Rule {}

    record Or(Rule left, Rule right) implements Rule {}

    // tag::matches[]
    default boolean matches(Item item) {
        return switch (this) {
            case CategoryIs(var category) -> item.category().equals(category);
            case CheaperThan(var limit) -> item.price().compareTo(limit) < 0;
            case Not(var rule) -> !rule.matches(item);
            case And(var left, var right) -> left.matches(item) && right.matches(item);
            case Or(var left, var right) -> left.matches(item) || right.matches(item);
        };
    }
    // end::matches[]

    /** The rule in the language of {@link RuleParser}. */
    default String asText() {
        return switch (this) {
            case CategoryIs(var category) -> "category = " + category;
            case CheaperThan(var limit) -> "price < " + limit.toPlainString();
            case Not(var rule) -> "not " + rule.asText();
            case And(var left, var right) -> "(" + left.asText() + " and " + right.asText() + ")";
            case Or(var left, var right) -> "(" + left.asText() + " or " + right.asText() + ")";
        };
    }
}
