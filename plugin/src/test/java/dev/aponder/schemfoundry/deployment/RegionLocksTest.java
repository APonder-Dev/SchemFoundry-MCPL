package dev.aponder.schemfoundry.deployment;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RegionLocksTest {
    final UUID world = UUID.randomUUID();

    @Test
    void overlappingRegionsConflictAdjacentOnesDoNot() {
        RegionLocks locks = new RegionLocks();
        UUID a = UUID.randomUUID();
        assertTrue(locks.tryLock(a, world, new BlockBounds(0, 0, 0, 9, 9, 9)));
        assertFalse(locks.tryLock(UUID.randomUUID(), world, new BlockBounds(9, 9, 9, 12, 12, 12)), "shares a corner");
        assertTrue(locks.tryLock(UUID.randomUUID(), world, new BlockBounds(10, 0, 0, 19, 9, 9)), "adjacent");
        assertTrue(locks.tryLock(UUID.randomUUID(), UUID.randomUUID(), new BlockBounds(0, 0, 0, 9, 9, 9)), "other world");
        assertTrue(locks.tryLock(a, world, new BlockBounds(0, 0, 0, 9, 9, 9)), "re-entrant");
        locks.unlock(a);
        assertTrue(locks.tryLock(UUID.randomUUID(), world, new BlockBounds(5, 5, 5, 6, 6, 6)));
    }
}
