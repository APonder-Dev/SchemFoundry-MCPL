package dev.aponder.schemfoundry.placement;

/** Column queries used for elevation resolution. */
public interface ColumnSampler extends BlockSampler {
    int UNKNOWN = Integer.MIN_VALUE;

    /** Y of the highest supporting (solid, non-leaf) block in the column, or UNKNOWN. */
    int surfaceY(int x, int z);

    /**
     * Highest bedrock Y within the lower bedrock floor scan window [worldMinY, worldMinY + scanHeight),
     * or UNKNOWN if the column has no lower bedrock floor. Upper bedrock (Nether roof) is never inspected.
     */
    int bedrockFloorTop(int x, int z, int scanHeight);
}
