package dev.aponder.schemfoundry.api.protection;

/** Kinds of world modification a deployment performs. Providers must check each separately. */
public enum ProtectionAction {
    /** An existing non-air block is removed (excavation). */
    BREAK,
    /** A block is written into a position that is currently air. */
    PLACE,
    /** A block is written over an existing non-air block. */
    REPLACE,
    /** A schematic entity (armor stand, item frame, painting, ...) is spawned at the position. */
    ENTITY_PLACE
}
