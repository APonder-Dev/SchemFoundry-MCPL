package dev.aponder.schemfoundry.placement;

import dev.aponder.schemfoundry.api.protection.ProtectionAction;

/** Classified per-cell action against the current world state. */
public final class CellAction {
    public static final byte NONE = 0;
    public static final byte BREAK = 1;
    public static final byte PLACE = 2;
    public static final byte REPLACE = 3;

    private CellAction() {
    }

    public static byte of(ProtectionAction a) {
        return switch (a) {
            case BREAK -> BREAK;
            case PLACE -> PLACE;
            case REPLACE -> REPLACE;
            case ENTITY_PLACE -> throw new IllegalArgumentException("ENTITY_PLACE is not a cell action");
        };
    }
}
