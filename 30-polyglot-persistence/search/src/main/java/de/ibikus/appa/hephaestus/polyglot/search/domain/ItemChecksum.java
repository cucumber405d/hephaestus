package de.ibikus.appa.hephaestus.polyglot.search.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * The same calculation as CardChecksum in the catalog: {@code <count>:<first 12 hex digits of SHA-256>} over the lines
 * {@code id:version} in the order of the ids. Services share no code, so both tests hold the same example.
 */
public final class ItemChecksum {

    private final MessageDigest digest;
    private long count;

    public ItemChecksum() {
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
