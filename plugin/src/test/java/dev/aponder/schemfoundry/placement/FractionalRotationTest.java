package dev.aponder.schemfoundry.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.sk89q.worldedit.math.Vector3;
import com.sk89q.worldedit.math.transform.AffineTransform;
import dev.aponder.schemfoundry.api.model.Rotation;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Entity positions use the same rotation as FAWE's entity transform. */
class FractionalRotationTest {
    @ParameterizedTest
    @EnumSource(Rotation.class)
    void matchesFawe(Rotation r) {
        AffineTransform t = new AffineTransform().rotateY(-r.degrees());
        double[][] pts = {{1.0, -1.0}, {0.25, 3.75}, {-2.5, 0.5}};
        for (double[] p : pts) {
            Vector3 v = t.apply(Vector3.at(p[0], 0, p[1]));
            assertEquals(v.x(), r.rotateXd(p[0], p[1]), 1e-9);
            assertEquals(v.z(), r.rotateZd(p[0], p[1]), 1e-9);
        }
    }
}
