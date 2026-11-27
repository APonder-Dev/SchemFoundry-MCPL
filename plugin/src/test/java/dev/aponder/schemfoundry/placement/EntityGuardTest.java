package dev.aponder.schemfoundry.placement;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.aponder.schemfoundry.api.model.Rotation;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.junit.jupiter.api.Test;

class EntityGuardTest {
    /** 3x3x3 template: solid floor (y=0), air above; air is untouched when not excavating. */
    static PlacementTemplate floor(boolean excavate) {
        return PlacementTemplate.build(new int[] {0, 0, 0}, new int[] {2, 2, 2}, new int[] {1, 0, 1}, Rotation.NONE,
                excavate, 0, new PlacementTemplate.CellSource() {
                    @Override
                    public byte kind(int x, int y, int z) {
                        return y == 0 ? CellKind.PLACE_SOLID : CellKind.CLEAR;
                    }

                    @Override
                    public Object block(int x, int y, int z) {
                        return "b";
                    }
                }, UnaryOperator.identity());
    }

    @Test
    void entityOnTopOfAnUntouchedVolumeDoesNotBlock() {
        // Surface build without excavation: the player stands at y=1..2 where nothing is written.
        assertFalse(EntityGuard.occupies(floor(false), 10, 64, 10, new EntityGuard.Box(10, 65, 10, 10, 66, 10)));
    }

    @Test
    void entityInsideExcavatedOrPlacedCellsBlocks() {
        assertTrue(EntityGuard.occupies(floor(true), 10, 64, 10, new EntityGuard.Box(10, 65, 10, 10, 66, 10)));
        assertTrue(EntityGuard.occupies(floor(false), 10, 64, 10, new EntityGuard.Box(9, 64, 9, 9, 65, 9)));
    }

    @Test
    void entityOutsideTheBoundsDoesNotBlock() {
        assertFalse(EntityGuard.occupies(floor(true), 10, 64, 10, new EntityGuard.Box(20, 64, 20, 20, 66, 20)));
    }

    @Test
    void boundingBoxEdgesAreNotOverCounted() {
        EntityGuard.Box b = EntityGuard.Box.of(new org.bukkit.util.BoundingBox(4.7, 64.0, 4.7, 5.3, 65.8, 5.3));
        assertTrue(b.minX() == 4 && b.maxX() == 5 && b.minY() == 64 && b.maxY() == 65);
        EntityGuard.Box exact = EntityGuard.Box.of(new org.bukkit.util.BoundingBox(3.0, 64.0, 3.0, 4.0, 65.0, 4.0));
        assertTrue(exact.maxX() == 3 && exact.maxY() == 64, "a box ending exactly on a block edge stays in one block");
    }

    @Test
    void policyTokens() {
        Set<String> def = Set.of("PLAYER", "ARMOR_STAND", "HANGING", "VEHICLE", "TAMED", "NAMED", "VILLAGER");
        Player p = mock(Player.class);
        when(p.getType()).thenReturn(EntityType.PLAYER);
        assertTrue(EntityGuard.blocks(p, def));
        ArmorStand stand = mock(ArmorStand.class);
        when(stand.getType()).thenReturn(EntityType.ARMOR_STAND);
        assertTrue(EntityGuard.blocks(stand, def));
        Zombie z = mock(Zombie.class);
        when(z.getType()).thenReturn(EntityType.ZOMBIE);
        assertFalse(EntityGuard.blocks(z, def), "hostile mobs do not block by default");
        assertTrue(EntityGuard.blocks(z, Set.of("LIVING")));
        assertTrue(EntityGuard.blocks(z, Set.of("ZOMBIE")), "exact type names work");
        Wolf tame = mock(Wolf.class);
        when(tame.getType()).thenReturn(EntityType.WOLF);
        when(tame.isTamed()).thenReturn(true);
        assertTrue(EntityGuard.blocks(tame, def));
        Wolf wild = mock(Wolf.class);
        when(wild.getType()).thenReturn(EntityType.WOLF);
        assertFalse(EntityGuard.blocks(wild, def));
        assertFalse(EntityGuard.blocks(p, Set.of()), "an empty policy blocks nothing");
    }
}
