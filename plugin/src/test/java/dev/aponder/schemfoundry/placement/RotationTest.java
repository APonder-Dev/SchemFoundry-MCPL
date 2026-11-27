package dev.aponder.schemfoundry.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.sk89q.worldedit.math.Vector3;
import com.sk89q.worldedit.math.transform.AffineTransform;
import dev.aponder.schemfoundry.api.model.Rotation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Position rotation must agree with the FAWE transform used to rotate block states. */
class RotationTest {
    @ParameterizedTest
    @EnumSource(Rotation.class)
    void matchesFaweAffineTransform(Rotation r) {
        AffineTransform t = new AffineTransform().rotateY(-r.degrees());
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                Vector3 v = t.apply(Vector3.at(dx, 0, dz));
                assertEquals(Math.round(v.x()), r.rotateX(dx, dz), r + " x of " + dx + "," + dz);
                assertEquals(Math.round(v.z()), r.rotateZ(dx, dz), r + " z of " + dx + "," + dz);
            }
        }
    }

    @Test
    void clockwiseTurnsNorthToEast() {
        // north = -Z, east = +X
        assertEquals(1, Rotation.CLOCKWISE_90.rotateX(0, -1));
        assertEquals(0, Rotation.CLOCKWISE_90.rotateZ(0, -1));
    }

    @Test
    void cyclesAndParses() {
        assertEquals(Rotation.NONE, Rotation.CLOCKWISE_270.next());
        assertEquals(Rotation.CLOCKWISE_90, Rotation.fromDegrees(-270));
    }
}
