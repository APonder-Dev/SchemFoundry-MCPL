package dev.aponder.schemfoundry.api.protection;

@FunctionalInterface
public interface PositionVisitor {
    /** @return {@code false} to stop iterating */
    boolean visit(int x, int y, int z);
}
