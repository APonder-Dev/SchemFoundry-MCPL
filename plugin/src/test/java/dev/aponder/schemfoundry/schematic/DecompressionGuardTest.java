package dev.aponder.schemfoundry.schematic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DecompressionGuardTest {
    @TempDir
    Path dir;

    private Path gzip(String name, long zeros) throws IOException {
        Path f = dir.resolve(name);
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(f))) {
            byte[] buf = new byte[65536];
            for (long written = 0; written < zeros; written += buf.length) {
                out.write(buf, 0, (int) Math.min(buf.length, zeros - written));
            }
        }
        return f;
    }

    @Test
    void acceptsNormalFiles() throws Exception {
        assertEquals(1000, DecompressionGuard.check(gzip("ok.schem", 1000), 1 << 20, 1 << 20));
    }

    @Test
    void rejectsDecompressionBombs() throws Exception {
        Path bomb = gzip("bomb.schem", 64L << 20); // 64 MiB of zeros compresses to ~64 KiB
        IOException e = assertThrows(IOException.class, () -> DecompressionGuard.check(bomb, 1 << 20, 8L << 20));
        assertTrue(e.getMessage().contains("decompresses beyond"));
    }

    @Test
    void rejectsOversizedCompressedFiles() throws Exception {
        Path f = gzip("big.schem", 10_000);
        assertThrows(IOException.class, () -> DecompressionGuard.check(f, 10, 1 << 20));
    }

    @Test
    void rejectsNonGzipAndTruncatedData() throws Exception {
        Path plain = dir.resolve("plain.schem");
        Files.writeString(plain, "definitely not nbt");
        assertThrows(IOException.class, () -> DecompressionGuard.check(plain, 1 << 20, 1 << 20));
        Path ok = gzip("t.schem", 50_000);
        byte[] all = Files.readAllBytes(ok);
        Path cut = dir.resolve("cut.schem");
        Files.write(cut, java.util.Arrays.copyOf(all, all.length / 2));
        assertThrows(IOException.class, () -> DecompressionGuard.check(cut, 1 << 20, 1 << 20));
        Path empty = dir.resolve("empty.schem");
        Files.write(empty, new byte[0]);
        assertThrows(IOException.class, () -> DecompressionGuard.check(empty, 1 << 20, 1 << 20));
    }
}
