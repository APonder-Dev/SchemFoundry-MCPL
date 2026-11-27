package dev.aponder.schemfoundry.preview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.preview.wireframe.WireframeRenderer;
import org.junit.jupiter.api.Test;

class WireframeRendererTest {
    @Test
    void smallStructuresUseConfiguredSpacing() {
        assertEquals(1.5, WireframeRenderer.spacing(new BlockBounds(0, 0, 0, 4, 4, 4), 1.5, 200));
    }

    @Test
    void largeStructuresAdaptSpacingToBudget() {
        BlockBounds big = new BlockBounds(0, 0, 0, 199, 99, 199);
        double sp = WireframeRenderer.spacing(big, 1.5, 200);
        double points = 4.0 * (200 + 100 + 200) / sp;
        assertTrue(points <= 200.0001, "points=" + points);
    }
}
