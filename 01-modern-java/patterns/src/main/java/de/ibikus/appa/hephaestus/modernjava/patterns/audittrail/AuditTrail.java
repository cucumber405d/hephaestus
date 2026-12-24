package de.ibikus.appa.hephaestus.modernjava.patterns.audittrail;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.OptionalLong;

/**
 * Who did what and when. Each entry carries the hash of the one before it, so a changed, removed or moved entry breaks
 * the chain. The chain does not prevent anything and has two blind spots: a cut-off end, and a chain that somebody has
 * computed anew. Both show only against a hash kept where the writer of the trail cannot reach it.
 */
public final class AuditTrail {

    public record Entry(
            long number, Instant at, String actor, String action, String subject, String previous, String hash) {}

    static final String START = "0".repeat(64);

    private final Clock clock;
    private final List<Entry> entries = new ArrayList<>();

    public AuditTrail(Clock clock) {
        this.clock = clock;
    }

    /** @param actor from the verified login, never from a field the caller fills in */
    public synchronized void record(String actor, String action, String subject) {
        if (actor.isBlank()) {
            throw new IllegalArgumentException("Nobody did it?");
        }
        entries.add(entry(entries.size() + 1L, clock.instant(), actor, action, subject, head()));
    }

    /** The newest hash. Kept elsewhere from time to time, it vouches for everything up to here. */
    public synchronized String head() {
        return head(entries);
    }

    public synchronized List<Entry> entries() {
        return List.copyOf(entries);
    }

    // tag::verify[]
    /** The number of the first entry that does not fit; empty when the chain holds. */
    public static OptionalLong firstBroken(List<Entry> entries) {
        var previous = START;
        long number = 0;
        for (var entry : entries) {
            number++;
            var expected = entry(number, entry.at(), entry.actor(), entry.action(), entry.subject(), previous);
            if (!entry.equals(expected)) {
                return OptionalLong.of(number);
            }
            previous = entry.hash();
        }
        return OptionalLong.empty();
    }

    /** Whether the trail still contains the history that had this head. */
    public static boolean vouchedFor(List<Entry> entries, String head) {
        return firstBroken(entries).isEmpty()
                && entries.stream().anyMatch(entry -> entry.hash().equals(head));
    }
    // end::verify[]

    static Entry entry(long number, Instant at, String actor, String action, String subject, String previous) {
        var hash = sha256(List.of(String.valueOf(number), at.toString(), actor, action, subject, previous));
        return new Entry(number, at, actor, action, subject, previous, hash);
    }

    private static String head(List<Entry> entries) {
        return entries.isEmpty() ? START : entries.getLast().hash();
    }

    private static String sha256(List<String> fields) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (var field : fields) {
                // with its length, or "Hans" + "el" would be the same as "Hansel"
                digest.update((field.length() + ":" + field).getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
