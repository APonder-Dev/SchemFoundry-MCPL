package dev.aponder.schemfoundry.schematic;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipException;

/** Rejects oversized or non-gzip schematic files before they reach the FAWE reader. */
public final class DecompressionGuard {
    private DecompressionGuard() {
    }

    /** @return the decompressed size in bytes */
    public static long check(Path file, long maxCompressedBytes, long maxDecompressedBytes) throws IOException {
        long size = Files.size(file);
        if (size > maxCompressedBytes) {
            throw new IOException("Schematic file is too large (" + size + " bytes, limit " + maxCompressedBytes + ")");
        }
        if (size == 0) {
            throw new IOException("Schematic file is empty");
        }
        long total = 0;
        try (InputStream in = new GZIPInputStream(Files.newInputStream(file), 8192)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > maxDecompressedBytes) {
                    throw new IOException("Schematic decompresses beyond the limit of " + maxDecompressedBytes + " bytes");
                }
            }
        } catch (ZipException e) {
            throw new IOException("Schematic is corrupt or not a gzip-compressed schematic: " + e.getMessage(), e);
        } catch (java.io.EOFException e) {
            throw new IOException("Schematic is truncated: " + e.getMessage(), e);
        }
        return total;
    }
}
