package dev.aponder.schemfoundry.util;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.Material;

/**
 * Name-based material classification. Matching by name keeps the plugin working across Minecraft
 * versions where some materials do not exist.
 */
public final class Materials {
    private Materials() {
    }

    public static boolean isAir(Material m) {
        return m == Material.AIR || m == Material.CAVE_AIR || m == Material.VOID_AIR;
    }

    public static boolean isFluid(Material m) {
        String n = m.name();
        return n.equals("WATER") || n.equals("LAVA") || n.equals("BUBBLE_COLUMN") || n.equals("KELP")
                || n.equals("KELP_PLANT") || n.equals("SEAGRASS") || n.equals("TALL_SEAGRASS");
    }

    public static boolean isGravity(Material m) {
        String n = m.name();
        return n.equals("SAND") || n.equals("RED_SAND") || n.equals("GRAVEL") || n.endsWith("CONCRETE_POWDER")
                || n.endsWith("ANVIL") || n.equals("DRAGON_EGG") || n.equals("POINTED_DRIPSTONE")
                || n.equals("SCAFFOLDING") || n.equals("SUSPICIOUS_SAND") || n.equals("SUSPICIOUS_GRAVEL");
    }

    /** Blocks holding inventories. */
    public static boolean isContainer(Material m) {
        String n = m.name();
        return n.endsWith("CHEST") || n.equals("BARREL") || n.endsWith("SHULKER_BOX") || n.equals("HOPPER")
                || n.endsWith("FURNACE") || n.equals("SMOKER") || n.equals("DISPENSER") || n.equals("DROPPER")
                || n.equals("BREWING_STAND") || n.equals("LECTERN") || n.equals("CHISELED_BOOKSHELF")
                || n.equals("DECORATED_POT") || n.equals("CRAFTER") || n.equals("JUKEBOX") || n.equals("CAMPFIRE")
                || n.equals("SOUL_CAMPFIRE") || n.equals("BEEHIVE") || n.equals("BEE_NEST");
    }

    /** Blocks that can execute commands or otherwise carry privileged behavior. */
    public static boolean isCommandCapable(Material m) {
        String n = m.name();
        return n.endsWith("COMMAND_BLOCK") || n.equals("STRUCTURE_BLOCK") || n.equals("JIGSAW")
                || n.equals("STRUCTURE_VOID") || n.equals("TEST_BLOCK") || n.equals("TEST_INSTANCE_BLOCK");
    }

    public static boolean isSpawner(Material m) {
        String n = m.name();
        return n.equals("SPAWNER") || n.equals("TRIAL_SPAWNER") || n.equals("VAULT");
    }

    /** Other block entities whose data is valuable or protected. */
    public static boolean isSensitive(Material m) {
        String n = m.name();
        return isContainer(m) || isCommandCapable(m) || isSpawner(m) || n.equals("BEACON")
                || n.equals("END_PORTAL_FRAME") || n.equals("END_PORTAL") || n.equals("END_GATEWAY")
                || n.equals("NETHER_PORTAL") || n.equals("CONDUIT") || n.equals("RESPAWN_ANCHOR")
                || n.equals("REINFORCED_DEEPSLATE") || n.equals("BARRIER") || n.equals("LIGHT")
                || n.endsWith("_BED") || n.endsWith("SIGN") || n.endsWith("BANNER") || n.endsWith("_HEAD")
                || n.endsWith("_SKULL");
    }

    public static boolean isSign(Material m) {
        return m.name().endsWith("SIGN");
    }

    /** Parses a list of material names, logging (not failing on) names unknown to this server version. */
    public static Set<Material> parse(Collection<String> names, Logger logger, String context) {
        Set<Material> out = new HashSet<>();
        for (String name : names) {
            Material m = Material.matchMaterial(name.trim().toUpperCase(Locale.ROOT));
            if (m == null) {
                logger.fine("Unknown material '" + name + "' in " + context + " (not present in this version)");
            } else {
                out.add(m);
            }
        }
        return out;
    }
}
