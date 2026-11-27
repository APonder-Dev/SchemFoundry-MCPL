package dev.aponder.schemfoundry.config;

import dev.aponder.schemfoundry.api.model.BlueprintInfo;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

/** One immutable entry of blueprints.yml. */
public final class BlueprintDefinition {
    public static final Pattern ID = Pattern.compile("[a-z0-9_\\-]{1,48}");

    public final String id;
    public final boolean enabled;
    public final String schematic;
    public final Material itemMaterial;
    public final String itemName;
    public final List<String> itemLore;
    public final Integer customModelData;
    public final AnchorMode anchorMode;
    public final int[] anchorOffset;
    public final Set<PlacementMode> allowedModes;
    public final PlacementMode defaultMode;
    public final boolean allowRotation;
    public final int surfaceOffset;
    public final boolean excavation;
    public final int maxExcavationBlocks;
    public final boolean allowGhost;
    public final Settings.PreviewMode previewMode;
    public final Set<String> allowedWorlds;
    public final String permission;
    public final int maxUsesPerPlayer;
    public final int cooldownSeconds;
    public final boolean requireClaimPermission;
    public final int uses;
    public final double costMoney;
    public final int costXpLevels;
    public final Map<Material, Integer> costItems;
    public final boolean allowContainerData;
    public final boolean allowCommandBlocks;
    public final boolean allowSpawners;
    public final boolean allowEntities;
    public final Settings.ConstructionMode constructionMode;

    public BlueprintDefinition(String id, ConfigurationSection s, Settings settings) {
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid blueprint id '" + id + "' (allowed: a-z 0-9 _ -)");
        }
        this.id = id;
        enabled = s.getBoolean("enabled", true);
        schematic = require(s.getString("schematic"), "schematic");
        Material mat = Material.matchMaterial(s.getString("item.material", "PAPER"));
        itemMaterial = mat == null || !mat.isItem() || mat.isAir() ? Material.PAPER : mat;
        itemName = s.getString("item.name", "<gold>" + id + " Blueprint");
        itemLore = List.copyOf(s.getStringList("item.lore"));
        customModelData = s.isInt("item.custom-model-data") ? s.getInt("item.custom-model-data") : null;

        anchorMode = Settings.parseEnum(AnchorMode.class, s.getString("anchor.mode"), AnchorMode.BASE_CENTER);
        List<Integer> off = s.getIntegerList("anchor.offset");
        anchorOffset = new int[] {off.size() > 0 ? off.get(0) : 0, off.size() > 1 ? off.get(1) : 0,
                off.size() > 2 ? off.get(2) : 0};

        EnumSet<PlacementMode> modes = EnumSet.noneOf(PlacementMode.class);
        List<String> modeNames = s.getStringList("placement.allowed-modes");
        if (modeNames.isEmpty()) {
            modes.addAll(EnumSet.allOf(PlacementMode.class));
        } else {
            for (String m : modeNames) {
                modes.add(PlacementMode.parse(m));
            }
        }
        if (!settings.surfaceEnabled) {
            modes.remove(PlacementMode.SURFACE);
        }
        if (!settings.customYEnabled) {
            modes.remove(PlacementMode.CUSTOM_Y);
        }
        if (!settings.bedrockEnabled) {
            modes.remove(PlacementMode.BEDROCK);
        }
        allowedModes = Set.copyOf(modes);
        String dm = s.getString("placement.default-mode");
        PlacementMode chosen = dm == null ? null : PlacementMode.parse(dm);
        if (chosen == null || !modes.contains(chosen)) {
            chosen = modes.isEmpty() ? PlacementMode.SURFACE : modes.iterator().next();
        }
        defaultMode = chosen;
        allowRotation = s.getBoolean("placement.allow-rotation", true) && settings.allowRotation;
        surfaceOffset = Settings.clamp(s.getInt("placement.surface-offset", 0), -32, 32);

        excavation = s.getBoolean("excavation.enabled", true) && settings.excavationEnabled;
        maxExcavationBlocks = Math.min(settings.maxExcavationBlocks,
                Math.max(1, s.getInt("excavation.max-affected-blocks", settings.maxExcavationBlocks)));

        allowGhost = s.getBoolean("preview.allow-ghost", true);
        previewMode = Settings.parseEnum(Settings.PreviewMode.class, s.getString("preview.default-mode"),
                settings.defaultPreviewMode);

        allowedWorlds = Set.copyOf(s.getStringList("restrictions.allowed-worlds"));
        permission = s.getString("restrictions.permission", "");
        maxUsesPerPlayer = Math.max(0, s.getInt("restrictions.max-uses-per-player", 0));
        cooldownSeconds = Math.max(0, s.getInt("restrictions.cooldown-seconds", 0));
        boolean claim = s.getBoolean("restrictions.require-claim-permission", true);
        requireClaimPermission = claim || !settings.allowBlueprintOptOut;

        boolean singleUse = s.getBoolean("consumption.single-use", true);
        uses = singleUse ? 1 : Math.max(0, s.getInt("consumption.uses", 0));

        costMoney = Math.max(0, s.getDouble("cost.money", 0));
        costXpLevels = Math.max(0, s.getInt("cost.xp-levels", 0));
        Map<Material, Integer> items = new LinkedHashMap<>();
        for (String entry : s.getStringList("cost.items")) {
            String[] parts = entry.split(":");
            Material m = Material.matchMaterial(parts[0].trim());
            int amount = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 1;
            if (m == null || amount <= 0) {
                throw new IllegalArgumentException("Invalid cost item '" + entry + "' in blueprint " + id);
            }
            items.merge(m, amount, Integer::sum);
        }
        costItems = Map.copyOf(items);

        allowContainerData = s.getBoolean("security.allow-container-data", settings.allowContainerData);
        allowCommandBlocks = s.getBoolean("security.allow-command-blocks", settings.allowCommandBlocks);
        allowSpawners = s.getBoolean("security.allow-spawners", settings.allowSpawners);
        allowEntities = s.getBoolean("security.allow-entities", settings.allowEntityPasting);
        constructionMode = Settings.parseEnum(Settings.ConstructionMode.class, s.getString("construction.mode"),
                settings.constructionMode);
    }

    private static String require(String v, String key) {
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException("Missing required key '" + key + "'");
        }
        return v;
    }

    public boolean singleUse() {
        return uses == 1;
    }

    public boolean worldAllowed(String worldName) {
        return allowedWorlds.isEmpty() || allowedWorlds.contains(worldName);
    }

    public boolean hasCost() {
        return costMoney > 0 || costXpLevels > 0 || !costItems.isEmpty();
    }

    public BlueprintInfo info() {
        return new BlueprintInfo(id, itemName, schematic, enabled, allowedModes, singleUse(), uses, excavation,
                allowedWorlds);
    }

    public List<String> costDescription() {
        List<String> out = new ArrayList<>();
        if (costMoney > 0) {
            out.add(String.format(Locale.ROOT, "%.2f money", costMoney));
        }
        if (costXpLevels > 0) {
            out.add(costXpLevels + " XP levels");
        }
        costItems.forEach((m, a) -> out.add(a + "x " + m.name().toLowerCase(Locale.ROOT)));
        return out;
    }
}
