package dev.aponder.schemfoundry.schematic;

import dev.aponder.schemfoundry.util.Materials;
import java.util.Locale;
import org.bukkit.Material;

/** Decides how each schematic block entity is treated. Pure, so it can be unit tested. */
public record SecurityPolicy(boolean allowCommandBlocks, boolean allowSpawners, boolean allowContainerData,
                             boolean stripSignCommands) {
    public enum Decision { ALLOW, STRIP_DATA, REJECT }

    public Decision decide(Material material, boolean hasData, String dataText) {
        if (Materials.isCommandCapable(material)) {
            return allowCommandBlocks ? Decision.ALLOW : Decision.REJECT;
        }
        if (Materials.isSpawner(material)) {
            return allowSpawners ? Decision.ALLOW : Decision.REJECT;
        }
        if (!hasData) {
            return Decision.ALLOW;
        }
        if (Materials.isContainer(material)) {
            return allowContainerData ? Decision.ALLOW : Decision.STRIP_DATA;
        }
        if (Materials.isSign(material) && stripSignCommands && dataText != null) {
            String lower = dataText.toLowerCase(Locale.ROOT);
            if (lower.contains("command") || lower.contains("click_event") || lower.contains("clickevent")) {
                return Decision.STRIP_DATA;
            }
        }
        return Decision.ALLOW;
    }
}
