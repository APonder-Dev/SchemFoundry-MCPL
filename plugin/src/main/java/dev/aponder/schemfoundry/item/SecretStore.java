package dev.aponder.schemfoundry.item;

import dev.aponder.schemfoundry.util.AtomicFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;

/** Loads or creates the per-server item signing key (data/secret.key). Never share this file. */
public final class SecretStore {
    private SecretStore() {
    }

    public static byte[] loadOrCreate(Path file) throws IOException {
        if (Files.exists(file)) {
            byte[] key = Files.readAllBytes(file);
            if (key.length >= 32) {
                return key;
            }
            throw new IOException("Signing key " + file + " is corrupt (" + key.length + " bytes)");
        }
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        AtomicFiles.write(file, out -> out.write(key));
        try {
            file.toFile().setReadable(false, false);
            file.toFile().setReadable(true, true);
        } catch (SecurityException ignored) {
            // best effort
        }
        return key;
    }
}
