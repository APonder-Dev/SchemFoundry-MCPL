package dev.aponder.schemfoundry.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Append-only audit trail for administrative and security-relevant actions. */
public final class AuditLog {
    private final Path file;
    private final Logger logger;

    public AuditLog(Path file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    public synchronized void record(String actor, String action, String detail) {
        String line = Instant.now() + "\t" + actor + "\t" + action + "\t" + detail.replace('\n', ' ') + "\n";
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND, StandardOpenOption.WRITE);
        } catch (IOException e) {
            logger.log(Level.WARNING, "Could not write audit log entry: " + line.trim(), e);
        }
        logger.info("[audit] " + actor + " " + action + " " + detail);
    }
}
