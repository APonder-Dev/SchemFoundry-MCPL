package dev.aponder.schemfoundry.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SafePathsTest {
    @TempDir
    Path base;

    @Test
    void resolvesInsideBase() {
        assertEquals(base.toAbsolutePath().normalize().resolve("houses/hut.schem"),
                SafePaths.resolve(base, "houses/hut.schem"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../config.yml", "a/../../x.schem", "/etc/passwd", "C:\\Windows\\x", "..", "",
            "a//b.schem", "x:y.schem", "con\u0000.schem"})
    void rejectsTraversalAndAbsolutePaths(String name) {
        assertThrows(SecurityException.class, () -> SafePaths.resolve(base, name));
    }
}
