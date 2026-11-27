package dev.aponder.schemfoundry.deployment;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Prevents overlapping deployments (and unresolved recoveries) from running concurrently. Thread-safe. */
public final class RegionLocks {
    private record Lock(UUID world, BlockBounds bounds) {
    }

    private final Map<UUID, Lock> locks = new HashMap<>();

    /** @return true if the lock was acquired (or is already held by the same deployment) */
    public synchronized boolean tryLock(UUID deploymentId, UUID world, BlockBounds bounds) {
        Optional<UUID> other = conflict(world, bounds);
        if (other.isPresent() && !other.get().equals(deploymentId)) {
            return false;
        }
        locks.put(deploymentId, new Lock(world, bounds));
        return true;
    }

    public synchronized Optional<UUID> conflict(UUID world, BlockBounds bounds) {
        for (Map.Entry<UUID, Lock> e : locks.entrySet()) {
            Lock l = e.getValue();
            if (l.world.equals(world) && l.bounds.intersects(bounds)) {
                return Optional.of(e.getKey());
            }
        }
        return Optional.empty();
    }

    public synchronized void unlock(UUID deploymentId) {
        locks.remove(deploymentId);
    }

    public synchronized boolean holds(UUID deploymentId) {
        return locks.containsKey(deploymentId);
    }

    public synchronized int size() {
        return locks.size();
    }
}
