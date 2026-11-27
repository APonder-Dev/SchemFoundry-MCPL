package dev.aponder.schemfoundry.placement;

import org.bukkit.Material;

/** Read-only access to world materials. Thread-safety depends on the implementation. */
public interface BlockSampler {
    /** @return the material at the position, or null if it is unknown (not loaded / not captured) */
    Material material(int x, int y, int z);
}
