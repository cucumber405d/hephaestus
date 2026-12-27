package de.ibikus.appa.hephaestus.modernjava.patterns.claimcheck;

/** The ticket for a stored drawing: the hash of its content, so that it also tells whether the content is the same. */
public record Claim(String sha256) {

    public Claim {
        if (!sha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Not a SHA-256: " + sha256);
        }
    }
}
