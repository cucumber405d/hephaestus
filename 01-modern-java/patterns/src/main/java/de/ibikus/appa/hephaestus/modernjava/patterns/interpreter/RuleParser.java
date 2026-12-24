package de.ibikus.appa.hephaestus.modernjava.patterns.interpreter;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Reads a rule, one method per line of the grammar:
 *
 * <pre>
 * rule   = term { "or" term }
 * term   = factor { "and" factor }
 * factor = "not" factor | "(" rule ")" | "category" "=" word | "price" "&lt;" number
 * </pre>
 */
public final class RuleParser {

    private static final Pattern TOKEN = Pattern.compile("[()=<]|[^\\s()=<]+");

    private final Deque<String> tokens;

    private RuleParser(List<String> tokens) {
        this.tokens = new ArrayDeque<>(tokens);
    }

    public static Rule parse(String text) {
        var parser = new RuleParser(
                TOKEN.matcher(text).results().map(MatchResult::group).toList());
        var rule = parser.rule();
        if (!parser.tokens.isEmpty()) {
            throw new IllegalArgumentException("Unexpected: " + parser.tokens.peek());
        }
        return rule;
    }

    private Rule rule() {
        var left = term();
        while (accept("or")) {
            left = new Rule.Or(left, term());
        }
        return left;
    }

    private Rule term() {
        var left = factor();
        while (accept("and")) {
            left = new Rule.And(left, factor());
        }
        return left;
    }

    private Rule factor() {
        String token = next();
        return switch (token) {
            case "not" -> new Rule.Not(factor());
            case "(" -> {
                var inner = rule();
                expect(")");
                yield inner;
            }
            case "category" -> {
                expect("=");
                yield new Rule.CategoryIs(next());
            }
            case "price" -> {
                expect("<");
                yield new Rule.CheaperThan(
                        new BigDecimal(next())); // NumberFormatException is an IllegalArgumentException
            }
            default -> throw new IllegalArgumentException("Unexpected: " + token);
        };
    }

    private boolean accept(String token) {
        if (!token.equals(tokens.peek())) {
            return false;
        }
        tokens.remove();
        return true;
    }

    private void expect(String token) {
        if (!accept(token)) {
            throw new IllegalArgumentException("Expected " + token + ", got " + tokens.peek());
        }
    }

    private String next() {
        if (tokens.isEmpty()) {
            throw new IllegalArgumentException("Unexpected end of the rule");
        }
        return tokens.remove();
    }
}
