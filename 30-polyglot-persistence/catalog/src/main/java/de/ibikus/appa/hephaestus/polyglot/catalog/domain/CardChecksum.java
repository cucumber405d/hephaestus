package de.ibikus.appa.hephaestus.polyglot.catalog.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * {@code <count>:<first 12 hex digits of SHA-256>} over the lines {@code id:version}, added in the order of the ids.
 * Equal checksums of the catalog and of the search index mean: the same items in the same versions.
 */
public final class CardChecksum {

    private final MessageDigest digest;
    private long count;

    public CardChecksum() {
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public void add(UUID id, long version) {
        digest.update((id + ":" + version + "\n").getBytes(StandardCharsets.UTF_8));
        count++;
    }

    /** Ends the calculation. */
    public String value() {
        return count + ":" + HexFormat.of().formatHex(digest.digest()).substring(0, 12);
    }
}
