package dev.aponder.schemfoundry.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.Rotation;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class PlacementTemplateTest {
    /** 5 x 3 x 2 box at clipboard coords 10..14, 64..66, 20..21 with one marker block and one structure void. */
    static final int[] MIN = {10, 64, 20};
    static final int[] MAX = {14, 66, 21};

    static PlacementTemplate.CellSource source() {
        return new PlacementTemplate.CellSource() {
            @Override
            public byte kind(int x, int y, int z) {
                if (x == 14 && y == 64 && z == 20) {
                    return CellKind.PLACE_SOLID; // marker
                }
                if (x == 10 && y == 66 && z == 21) {
                    return CellKind.NONE; // structure void
                }
                return y == 64 ? CellKind.PLACE_SOLID : CellKind.CLEAR;
            }

            @Override
            public Object block(int x, int y, int z) {
                return x + "," + y + "," + z;
            }
        };
    }

    @ParameterizedTest
    @EnumSource(Rotation.class)
    void rotatedBoundsHaveSwappedFootprint(Rotation r) {
        int[] anchor = {12, 64, 20};
        PlacementTemplate t = PlacementTemplate.build(MIN, MAX, anchor, r, true, 0, source(), UnaryOperator.identity());
        BlockBounds l = t.local();
        boolean quarter = r == Rotation.CLOCKWISE_90 || r == Rotation.CLOCKWISE_270;
        assertEquals(quarter ? 2 : 5, l.sizeX());
        assertEquals(quarter ? 5 : 2, l.sizeZ());
        assertEquals(3, l.sizeY());
        assertEquals(0, l.minY(), "base anchor sits on the lowest layer");
        // the marker at relative (+2, 0, 0) must land at the rotated offset and keep its source block
        int mx = r.rotateX(2, 0);
        int mz = r.rotateZ(2, 0);
        int idx = PlacementTemplate.index(l, mx, 0, mz);
        assertEquals(CellKind.PLACE_SOLID, t.cell(idx));
        assertEquals("14,64,20", t.target(idx));
    }

    @Test
    void excavationClearsAirAndKeepsStructureVoid() {
        PlacementTemplate t = PlacementTemplate.build(MIN, MAX, new int[] {10, 64, 20}, Rotation.NONE, true, 0, source(),
                UnaryOperator.identity());
        assertEquals(10, t.placeCount());
        assertEquals(30 - 10 - 1, t.clearCount());
        assertEquals(CellKind.NONE, t.cellAt(0, 2, 1));
    }

    @Test
    void withoutExcavationAirIsUntouched() {
        PlacementTemplate t = PlacementTemplate.build(MIN, MAX, new int[] {10, 64, 20}, Rotation.NONE, false, 3, source(),
                UnaryOperator.identity());
        assertEquals(0, t.clearCount());
        assertEquals(5, t.local().sizeX(), "clearance only applies when excavating");
    }

    @Test
    void clearanceExpandsSidesAndTopOnly() {
        PlacementTemplate t = PlacementTemplate.build(MIN, MAX, new int[] {10, 64, 20}, Rotation.NONE, true, 2, source(),
                UnaryOperator.identity());
        BlockBounds l = t.local();
        assertEquals(9, l.sizeX());
        assertEquals(6, l.sizeZ());
        assertEquals(0, l.minY());
        assertEquals(4, l.maxY());
        assertEquals(CellKind.CLEAR, t.cellAt(-2, 0, -2));
    }

    @Test
    void worldBoundsTranslateLocalBounds() {
        PlacementTemplate t = PlacementTemplate.build(MIN, MAX, new int[] {12, 64, 20}, Rotation.NONE, true, 0, source(),
                UnaryOperator.identity());
        assertEquals(new BlockBounds(-102, -48, 300, -98, -46, 301), t.worldBounds(-100, -48, 300));
    }

    @Test
    void frontVectorFollowsRotation() {
        PlacementTemplate t = PlacementTemplate.build(MIN, MAX, new int[] {12, 64, 20}, Rotation.CLOCKWISE_180, true, 0,
                source(), UnaryOperator.identity());
        assertEquals(0, t.frontX());
        assertEquals(1, t.frontZ());
    }
}
