package dev.aponder.schemfoundry.api.model;

import java.util.Locale;

/** How the base elevation of a placement is resolved. */
public enum PlacementMode {
    /** Base anchor rests on the terrain surface under the footprint. */
    SURFACE("surface"),
    /** Base anchor is placed at an explicit, player-chosen Y. */
    CUSTOM_Y("customy"),
    /** Base anchor rests directly above the lower bedrock floor. */
    BEDROCK("bedrock");

    private final String key;

    PlacementMode(String key) {
        this.key = key;
    }

    /** Lower-case key used in permissions ({@code schemfoundry.place.<key>}) and commands. */
    public String key() {
        return key;
    }

    public static PlacementMode parse(String input) {
        String s = input.trim().toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        for (PlacementMode m : values()) {
            if (m.key.equals(s)) {
                return m;
            }
        }
        if (s.equals("y") || s.equals("custom")) {
            return CUSTOM_Y;
        }
        throw new IllegalArgumentException("Unknown placement mode: " + input);
    }
}
