package dev.aponder.schemfoundry.economy;

import java.util.Map;

/** What was taken from a player for one deployment (persisted so it can be refunded after a crash). */
public record Charge(double money, int xpLevels, Map<String, Integer> items) {
    public static final Charge NONE = new Charge(0, 0, Map.of());

    public boolean isEmpty() {
        return money <= 0 && xpLevels <= 0 && (items == null || items.isEmpty());
    }
}
