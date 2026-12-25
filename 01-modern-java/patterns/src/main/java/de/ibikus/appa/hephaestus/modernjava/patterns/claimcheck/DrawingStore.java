package de.ibikus.appa.hephaestus.modernjava.patterns.claimcheck;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * The cloakroom: takes a large body, gives a claim. A directory plays the object store here. The sender checks the
 * drawing in before the message leaves, otherwise the receiver may come first; and somebody has to decide when a
 * drawing can be deleted, because the channel no longer does.
 */
public final class DrawingStore {

    private final Path directory;

    public DrawingStore(Path directory) {
        this.directory = directory;
    }

    public Claim check(byte[] drawing) throws IOException {
        var claim = claimOf(drawing);
        var unfinished = Files.createTempFile(directory, "drawing", ".part");
        Files.write(unfinished, drawing);
        Files.move(unfinished, directory.resolve(claim.sha256()), StandardCopyOption.REPLACE_EXISTING);
        return claim;
    }

    public byte[] redeem(Claim claim) throws IOException {
        var drawing = Files.readAllBytes(directory.resolve(claim.sha256()));
        if (!claimOf(drawing).equals(claim)) {
            throw new IOException("The stored drawing is not the one that was checked in: " + claim);
        }
        return drawing;
    }

    private static Claim claimOf(byte[] drawing) {
        try {
            return new Claim(HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(drawing)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every JDK has SHA-256", e);
        }
    }
}
