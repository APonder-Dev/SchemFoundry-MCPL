package dev.aponder.schemfoundry.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BlockPosTest {
    @ParameterizedTest
    @CsvSource({"0,0,0", "-1,-64,-1", "30000000,319,-30000000", "-29999999,-2048,29999999", "123,2047,-456"})
    void roundTrips(int x, int y, int z) {
        long p = BlockPos.pack(x, y, z);
        assertEquals(x, BlockPos.x(p));
        assertEquals(y, BlockPos.y(p));
        assertEquals(z, BlockPos.z(p));
    }

    @ParameterizedTest
    @CsvSource({"0,0", "-1,-1", "1875000,-1875000"})
    void chunkKeysRoundTrip(int cx, int cz) {
        long k = BlockPos.chunkKey(cx, cz);
        assertEquals(cx, BlockPos.chunkKeyX(k));
        assertEquals(cz, BlockPos.chunkKeyZ(k));
    }
}
