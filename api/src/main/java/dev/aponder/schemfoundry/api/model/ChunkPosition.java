package dev.aponder.schemfoundry.api.model;

/** Immutable chunk coordinate (block coordinate >> 4). */
public record ChunkPosition(int x, int z) {
    public static ChunkPosition ofBlock(int blockX, int blockZ) {
        return new ChunkPosition(blockX >> 4, blockZ >> 4);
    }
}
