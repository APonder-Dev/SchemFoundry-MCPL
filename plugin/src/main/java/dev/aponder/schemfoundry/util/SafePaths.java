package dev.aponder.schemfoundry.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Resolves user-supplied file names strictly inside an authorized base directory. */
public final class SafePaths {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_\\-./]{1,128}");

    private SafePaths() {
    }

    /**
     * @throws SecurityException if the name is absolute, contains traversal, or escapes the base
     *                           directory (including through symbolic links)
     */
    public static Path resolve(Path baseDir, String name) {
        if (name == null || !NAME.matcher(name).matches() || name.startsWith("/") || name.contains("..")
                || name.contains("//") || name.contains(":")) {
            throw new SecurityException("Illegal file name: " + name);
        }
        Path base;
        Path resolved;
        try {
            base = baseDir.toAbsolutePath().normalize();
            resolved = base.resolve(name).normalize();
        } catch (InvalidPathException e) {
            throw new SecurityException("Illegal file name: " + name, e);
        }
        if (!resolved.startsWith(base) || resolved.equals(base)) {
            throw new SecurityException("Path escapes the schematic directory: " + name);
        }
        if (Files.exists(resolved, LinkOption.NOFOLLOW_LINKS)) {
            try {
                Path realBase = base.toRealPath();
                Path real = resolved.toRealPath();
                if (!real.startsWith(realBase)) {
                    throw new SecurityException("Path escapes the schematic directory via a link: " + name);
                }
            } catch (IOException e) {
                throw new SecurityException("Cannot resolve " + name + ": " + e.getMessage(), e);
            }
        }
        return resolved;
    }
}
