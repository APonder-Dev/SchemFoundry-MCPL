package dev.aponder.schemfoundry.placement;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import org.junit.jupiter.api.Test;

class HeightCheckTest {
    @Test
    void maxHeightIsExclusive() {
        assertTrue(HeightCheck.check(new BlockBounds(0, -64, 0, 1, 319, 1), -64, 320).isEmpty());
        assertFalse(HeightCheck.check(new BlockBounds(0, 300, 0, 1, 320, 1), -64, 320).isEmpty());
    }

    @Test
    void minHeightIsInclusive() {
        assertTrue(HeightCheck.check(new BlockBounds(0, -64, 0, 1, -60, 1), -64, 320).isEmpty());
        assertFalse(HeightCheck.check(new BlockBounds(0, -65, 0, 1, -60, 1), -64, 320).isEmpty());
    }

    @Test
    void messageNamesRanges() {
        String msg = HeightCheck.check(new BlockBounds(0, 315, 0, 1, 325, 1), -64, 320).orElseThrow().message();
        assertTrue(msg.contains("315") && msg.contains("325") && msg.contains("-64") && msg.contains("319"), msg);
    }
}
