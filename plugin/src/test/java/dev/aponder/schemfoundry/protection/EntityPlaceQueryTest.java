package dev.aponder.schemfoundry.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.model.ChunkPosition;
import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.api.protection.ProtectionAction;
import dev.aponder.schemfoundry.placement.CellKind;
import dev.aponder.schemfoundry.placement.PlacementTemplate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

class EntityPlaceQueryTest {
    @Test
    void entityPositionsAreExposedAsEntityPlace() {
        PlacementTemplate t = PlacementTemplate.build(new int[] {0, 0, 0}, new int[] {0, 0, 0}, new int[] {0, 0, 0},
                Rotation.NONE, false, 0, new PlacementTemplate.CellSource() {
                    @Override
                    public byte kind(int x, int y, int z) {
                        return CellKind.PLACE_SOLID;
                    }

                    @Override
                    public Object block(int x, int y, int z) {
                        return "b";
                    }
                }, UnaryOperator.identity());
        PlanProtectionQuery q = new PlanProtectionQuery(mock(World.class), t, 0, 64, 0, new byte[] {2}, Set.of(),
                List.of(new BlockPosition(40, 65, 40)));
        assertEquals(1, q.count(ProtectionAction.ENTITY_PLACE));
        List<String> seen = new ArrayList<>();
        q.forEach(ProtectionAction.ENTITY_PLACE, (x, y, z) -> seen.add(x + "," + y + "," + z));
        assertEquals(List.of("40,65,40"), seen);
        assertTrue(q.chunks().contains(new ChunkPosition(2, 2)), "entity chunk is included for chunk-based providers");
    }
}
