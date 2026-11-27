package dev.aponder.schemfoundry.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.api.protection.ProtectionAction;
import dev.aponder.schemfoundry.placement.CellAction;
import dev.aponder.schemfoundry.placement.CellKind;
import dev.aponder.schemfoundry.placement.PlacementTemplate;
import dev.aponder.schemfoundry.util.BlockPos;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

class PlanProtectionQueryTest {
    @Test
    void exposesExactPositionsPerAction() {
        PlacementTemplate t = PlacementTemplate.build(new int[] {0, 0, 0}, new int[] {1, 0, 0}, new int[] {0, 0, 0},
                Rotation.NONE, true, 0, new PlacementTemplate.CellSource() {
                    @Override
                    public byte kind(int x, int y, int z) {
                        return x == 0 ? CellKind.PLACE_SOLID : CellKind.CLEAR;
                    }

                    @Override
                    public Object block(int x, int y, int z) {
                        return "b";
                    }
                }, UnaryOperator.identity());
        byte[] actions = {CellAction.REPLACE, CellAction.BREAK};
        PlanProtectionQuery q = new PlanProtectionQuery(mock(World.class), t, 100, -20, 50, actions,
                Set.of(BlockPos.chunkKey(6, 3)));
        assertEquals(1, q.count(ProtectionAction.BREAK));
        assertEquals(1, q.count(ProtectionAction.REPLACE));
        assertEquals(0, q.count(ProtectionAction.PLACE));
        List<String> breaks = new ArrayList<>();
        q.forEach(ProtectionAction.BREAK, (x, y, z) -> breaks.add(x + "," + y + "," + z));
        assertEquals(List.of("101,-20,50"), breaks);
        assertEquals(6, q.chunks().iterator().next().x());
    }
}
