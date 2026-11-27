package dev.aponder.schemfoundry.api.model;

/** Immutable integer block coordinate. */
public record BlockPosition(int x, int y, int z) {
    @Override
    public String toString() {
        return x + ", " + y + ", " + z;
    }
}
