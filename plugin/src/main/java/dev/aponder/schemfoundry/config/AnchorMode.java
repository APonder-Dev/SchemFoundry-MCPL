package dev.aponder.schemfoundry.config;

/** How a blueprint's base anchor is derived from its clipboard. */
public enum AnchorMode {
    /** Horizontal center of the footprint, lowest layer of the schematic. */
    BASE_CENTER,
    /** The clipboard origin's X/Z, lowest layer of the schematic. */
    BASE_ORIGIN,
    /** The clipboard origin exactly as saved (only correct if the author saved it at the base). */
    ORIGIN
}
