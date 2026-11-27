package dev.aponder.schemfoundry.placement;

/** Per-cell intent of a placement template. */
public final class CellKind {
    /** Position is not modified. */
    public static final byte NONE = 0;
    /** A solid schematic block is written. */
    public static final byte PLACE_SOLID = 1;
    /** A non-solid schematic block (glass pane, torch, slab, ...) is written. */
    public static final byte PLACE_OTHER = 2;
    /** Position is excavated to air. */
    public static final byte CLEAR = 3;

    private CellKind() {
    }

    public static boolean isPlace(byte kind) {
        return kind == PLACE_SOLID || kind == PLACE_OTHER;
    }
}
