package dev.aponder.schemfoundry.config;

import dev.aponder.schemfoundry.util.Materials;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;

/** Immutable, validated view of config.yml. Safety-critical options cannot be disabled. */
public final class Settings {
    public enum PreviewMode { WIREFRAME, GHOST }

    public enum GhostStyle { ACCURATE, SIMPLIFIED, LAYER, CUTAWAY }

    public enum Alignment { HIGHEST, LOWEST, AVERAGE }

    public enum CollisionPolicy { STRICT, EXCAVATE_ALLOWED_TERRAIN }

    public enum HazardPolicy { REJECT, ALLOW }

    public enum ConstructionMode { INSTANT, LAYERED }

    public final boolean debug;

    // preview
    public final boolean previewEnabled;
    public final PreviewMode defaultPreviewMode;
    public final boolean allowPreviewSwitching;
    public final int interactionRange;
    public final int gridSnap;
    public final int validateDelayTicks;
    public final int inactivityTimeoutSeconds;
    public final int sessionTimeoutSeconds;
    public final int maxActiveSessions;
    public final int revalidateSeconds;
    public final int snapshotCacheTicks;
    public final int actionBarIntervalTicks;
    public final int wireGlobalParticlesPerTick;
    public final int validationThreads;
    public final int journalRetentionDays;

    public final int wireRefreshTicks;
    public final double wireSpacing;
    public final int wireMaxParticles;
    public final int wireMaxDistance;
    public final boolean wireCorners;
    public final boolean wireFootprint;
    public final boolean wireOrientation;
    public final boolean wireAnchor;
    public final boolean wireConflicts;
    public final int wireMaxConflictMarkers;
    public final float wireParticleSize;
    public final Color colorValid;
    public final Color colorInvalid;
    public final Color colorPending;
    public final Color colorAdjusting;
    public final boolean useAdjustingColor;

    public final boolean ghostEnabled;
    public final GhostStyle ghostDefaultStyle;
    public final int ghostMaxBlocks;
    public final int ghostMaxChunks;
    public final int ghostMaxDistance;
    public final int ghostUpdatesPerTick;
    public final int ghostResendTicks;
    public final boolean ghostLayers;
    public final boolean ghostCutaway;
    public final boolean ghostRestoreOnExit;

    // placement
    public final boolean requireConfirmation;
    public final boolean allowRotation;
    public final boolean surfaceEnabled;
    public final boolean surfaceExcavation;
    public final Alignment surfaceAlignment;
    public final int surfaceMaxVariance;
    public final double surfaceMinSupport;
    public final boolean customYEnabled;
    public final boolean customYAllowUnderground;
    public final boolean bedrockEnabled;
    public final boolean bedrockRequireFoundation;
    public final int bedrockScanHeight;

    // excavation
    public final boolean excavationEnabled;
    public final boolean clearEntireVolume;
    public final int maxExcavationBlocks;
    public final int additionalClearance;
    public final boolean protectContainers;
    public final boolean protectSensitive;
    public final Set<Material> excavatable;
    public final Set<Material> replaceable;
    public final HazardPolicy fluidPolicy;
    public final HazardPolicy gravityPolicy;

    // collision
    public final java.util.Set<String> blockingEntities;
    public final CollisionPolicy surfacePolicy;
    public final CollisionPolicy undergroundPolicy;

    // protection
    public final boolean protectionEnabled;
    public final boolean denyUnknown;
    public final boolean revalidateBeforePaste;
    public final List<String> requiredProviders;
    public final boolean allowBypassPermission;
    public final boolean allowBlueprintOptOut;

    // deployment
    public final int maxConcurrentDeployments;
    public final int maxDeploymentsPerPlayer;
    public final int maxQueuedDeployments;
    public final boolean lockOverlapping;
    public final boolean rollbackOnFailure;
    public final boolean verifyAfterPaste;
    public final double verifyMaxMismatchRatio;
    public final int maxDeploymentSeconds;
    public final boolean autoRecoverInterrupted;

    // construction
    public final ConstructionMode constructionMode;
    public final int layerDelayTicks;
    public final boolean constructionEffects;

    // entities
    public final boolean allowEntityPasting;
    public final java.util.Set<String> allowedEntities;
    public final int maxSchematicEntities;

    // limits
    public final int maxSchematicDimension;
    public final long maxSchematicVolume;
    public final long maxSchematicFileBytes;
    public final long maxDecompressedBytes;
    public final int maxAffectedChunks;
    public final long maxSnapshotBlocks;
    public final long maxRecoveryStorageBytes;
    public final int recoveryRetentionDays;

    // items
    public final boolean blockCrafting;

    // security
    public final boolean allowCommandBlocks;
    public final boolean allowContainerData;
    public final boolean allowSpawners;
    public final boolean stripSignCommands;

    public final boolean selftestEnabled;

    public Settings(FileConfiguration c, Logger log) {
        debug = c.getBoolean("settings.debug", false);

        previewEnabled = c.getBoolean("preview.enabled", true);
        defaultPreviewMode = parseEnum(PreviewMode.class, c.getString("preview.default-mode"), PreviewMode.WIREFRAME);
        allowPreviewSwitching = c.getBoolean("preview.allow-switching", true);
        interactionRange = clamp(c.getInt("preview.interaction-range", 48), 4, 128);
        gridSnap = clamp(c.getInt("preview.grid-snap", 1), 1, 16);
        validateDelayTicks = clamp(c.getInt("preview.validate-delay-ticks", 10), 1, 200);
        inactivityTimeoutSeconds = clamp(c.getInt("preview.inactivity-timeout-seconds", 120), 5, 3600);
        revalidateSeconds = clamp(c.getInt("preview.revalidate-seconds", 20), 2, 600);
        snapshotCacheTicks = clamp(c.getInt("preview.snapshot-cache-ticks", 40), 0, 400);
        actionBarIntervalTicks = clamp(c.getInt("preview.action-bar-interval-ticks", 30), 5, 200);
        wireGlobalParticlesPerTick = clamp(c.getInt("preview.wireframe.global-max-particles-per-tick", 1500), 50,
                100000);
        validationThreads = clamp(c.getInt("performance.validation-threads",
                Math.max(2, Runtime.getRuntime().availableProcessors() / 4)), 1, 8);
        journalRetentionDays = clamp(c.getInt("recovery.journal-retention-days", 90), 1, 36500);
        sessionTimeoutSeconds = clamp(c.getInt("preview.session-timeout-seconds", 900), 30, 86400);
        maxActiveSessions = clamp(c.getInt("preview.max-active-sessions", 50), 1, 10000);

        String w = "preview.wireframe.";
        wireRefreshTicks = clamp(c.getInt(w + "refresh-ticks", 5), 1, 100);
        wireSpacing = Math.max(0.25, c.getDouble(w + "particle-spacing", 1.5));
        wireMaxParticles = clamp(c.getInt(w + "max-particles-per-update", 200), 16, 5000);
        wireMaxDistance = clamp(c.getInt(w + "max-distance", 64), 8, 256);
        wireCorners = c.getBoolean(w + "show-corners", true);
        wireFootprint = c.getBoolean(w + "show-footprint", true);
        wireOrientation = c.getBoolean(w + "show-orientation", true);
        wireAnchor = c.getBoolean(w + "show-anchor", true);
        wireConflicts = c.getBoolean(w + "show-conflicts", true);
        wireMaxConflictMarkers = clamp(c.getInt(w + "max-conflict-markers", 24), 0, 200);
        wireParticleSize = (float) Math.max(0.3, Math.min(4.0, c.getDouble(w + "particle-size", 1.0)));
        colorValid = color(c.getString(w + "colors.valid"), Color.LIME);
        colorInvalid = color(c.getString(w + "colors.invalid"), Color.RED);
        colorPending = color(c.getString(w + "colors.pending"), Color.YELLOW);
        colorAdjusting = color(c.getString(w + "colors.adjusting"), Color.AQUA);
        useAdjustingColor = c.getBoolean(w + "use-adjusting-color", true);

        String g = "preview.ghost.";
        ghostEnabled = c.getBoolean(g + "enabled", true);
        ghostDefaultStyle = parseEnum(GhostStyle.class, c.getString(g + "default-style"), GhostStyle.SIMPLIFIED);
        ghostMaxBlocks = clamp(c.getInt(g + "max-blocks", 5000), 1, 100000);
        ghostMaxChunks = clamp(c.getInt(g + "max-chunks", 16), 1, 256);
        ghostMaxDistance = clamp(c.getInt(g + "max-distance", 48), 8, 160);
        ghostUpdatesPerTick = clamp(c.getInt(g + "updates-per-tick", 500), 16, 20000);
        ghostResendTicks = clamp(c.getInt(g + "resend-interval-ticks", 200), 20, 6000);
        ghostLayers = c.getBoolean(g + "enable-layer-preview", true);
        ghostCutaway = c.getBoolean(g + "enable-underground-cutaway", false);
        ghostRestoreOnExit = true; // restoring the client view is mandatory

        requireConfirmation = c.getBoolean("placement.require-confirmation", true);
        allowRotation = c.getBoolean("placement.allow-rotation", true);
        int step = c.getInt("placement.rotation-step", 90);
        if (step != 90) {
            log.warning("placement.rotation-step=" + step + " is not supported; only 90 degree steps are possible.");
        }
        surfaceEnabled = c.getBoolean("placement.surface.enabled", true);
        surfaceExcavation = c.getBoolean("placement.surface.excavation", false);
        surfaceAlignment = parseEnum(Alignment.class, c.getString("placement.surface.alignment"), Alignment.HIGHEST);
        surfaceMaxVariance = clamp(c.getInt("placement.surface.max-height-variance", 4), 0, 64);
        surfaceMinSupport = Math.max(0, Math.min(1, c.getDouble("placement.surface.min-support-ratio", 0.6)));
        customYEnabled = c.getBoolean("placement.custom-y.enabled", true);
        customYAllowUnderground = c.getBoolean("placement.custom-y.allow-underground", true);
        bedrockEnabled = c.getBoolean("placement.bedrock.enabled", true);
        bedrockRequireFoundation = c.getBoolean("placement.bedrock.require-valid-foundation", true);
        bedrockScanHeight = clamp(c.getInt("placement.bedrock.scan-height", 8), 1, 32);
        if (!c.getBoolean("placement.bedrock.preserve-bedrock", true)) {
            log.warning("placement.bedrock.preserve-bedrock cannot be disabled; bedrock is never replaced.");
        }

        excavationEnabled = c.getBoolean("excavation.enabled", true);
        clearEntireVolume = c.getBoolean("excavation.clear-entire-schematic-volume", true);
        maxExcavationBlocks = clamp(c.getInt("excavation.max-affected-blocks", 50000), 1, 5_000_000);
        additionalClearance = clamp(c.getInt("excavation.additional-clearance", 0), 0, 8);
        if (!c.getBoolean("excavation.suppress-drops", true) || !c.getBoolean("excavation.suppress-mining-xp", true)) {
            log.warning("Excavation never produces drops or experience; suppress-drops/suppress-mining-xp are forced on.");
        }
        protectContainers = c.getBoolean("excavation.protect-containers", true);
        protectSensitive = c.getBoolean("excavation.protect-sensitive-blocks", true);
        if (!c.getBoolean("excavation.protect-bedrock", true)) {
            log.warning("excavation.protect-bedrock cannot be disabled; bedrock is never removed.");
        }
        excavatable = Materials.parse(c.getStringList("excavation.allowed-materials"), log, "excavation.allowed-materials");
        replaceable = Materials.parse(c.getStringList("excavation.replaceable-materials"), log,
                "excavation.replaceable-materials");
        fluidPolicy = parseEnum(HazardPolicy.class, c.getString("excavation.fluid-policy"), HazardPolicy.REJECT);
        gravityPolicy = parseEnum(HazardPolicy.class, c.getString("excavation.gravity-policy"), HazardPolicy.REJECT);

        java.util.List<String> blocking = c.isList("collision.blocking-entities")
                ? c.getStringList("collision.blocking-entities")
                : List.of("PLAYER", "ARMOR_STAND", "HANGING", "VEHICLE", "TAMED", "NAMED", "VILLAGER");
        blockingEntities = blocking.stream().map(v -> v.trim().toUpperCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        surfacePolicy = parseEnum(CollisionPolicy.class, c.getString("collision.surface-policy"), CollisionPolicy.STRICT);
        undergroundPolicy = parseEnum(CollisionPolicy.class, c.getString("collision.underground-policy"),
                CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN);

        protectionEnabled = c.getBoolean("protection.enabled", true);
        denyUnknown = c.getBoolean("protection.deny-unknown-results", true);
        revalidateBeforePaste = c.getBoolean("protection.revalidate-before-paste", true);
        requiredProviders = c.getStringList("protection.required-providers").stream()
                .map(s -> s.toLowerCase(Locale.ROOT)).toList();
        allowBypassPermission = c.getBoolean("protection.allow-bypass-permission", false);
        allowBlueprintOptOut = c.getBoolean("protection.allow-blueprint-opt-out", false);

        maxConcurrentDeployments = clamp(c.getInt("deployment.max-concurrent", 2), 1, 16);
        maxDeploymentsPerPlayer = clamp(c.getInt("deployment.max-per-player", 1), 1, 16);
        maxQueuedDeployments = clamp(c.getInt("deployment.max-queued", 20), 0, 60);
        lockOverlapping = c.getBoolean("deployment.lock-overlapping-regions", true);
        rollbackOnFailure = c.getBoolean("deployment.rollback-on-failure", true);
        verifyAfterPaste = c.getBoolean("deployment.verify-after-paste", true);
        verifyMaxMismatchRatio = Math.max(0, Math.min(1, c.getDouble("deployment.verify-max-mismatch-ratio", 0.0)));
        maxDeploymentSeconds = clamp(c.getInt("deployment.max-duration-seconds", 300), 10, 7200);
        autoRecoverInterrupted = c.getBoolean("deployment.auto-recover-interrupted", true);
        if (!c.getBoolean("deployment.persist-transactions", true)
                || !c.getBoolean("deployment.require-recovery-snapshot", true)) {
            log.warning("Transaction persistence and recovery snapshots are mandatory and cannot be disabled.");
        }

        constructionMode = parseEnum(ConstructionMode.class, c.getString("construction.mode"), ConstructionMode.INSTANT);
        layerDelayTicks = clamp(c.getInt("construction.layer-delay-ticks", 4), 0, 200);
        constructionEffects = c.getBoolean("construction.effects", true);

        allowEntityPasting = c.getBoolean("security.allow-entity-pasting", false);
        java.util.List<String> ents = c.isList("security.allowed-entities") ? c.getStringList("security.allowed-entities")
                : List.of("armor_stand", "item_frame", "glow_item_frame", "painting");
        allowedEntities = ents.stream().map(v -> {
            String n = v.trim().toLowerCase(Locale.ROOT);
            return n.contains(":") ? n : "minecraft:" + n;
        }).collect(java.util.stream.Collectors.toUnmodifiableSet());
        maxSchematicEntities = clamp(c.getInt("limits.max-schematic-entities", 64), 0, 4096);

        maxSchematicDimension = clamp(c.getInt("limits.max-schematic-dimension", 256), 1, 2048);
        maxSchematicVolume = Math.max(1, c.getLong("limits.max-schematic-volume", 1_000_000));
        maxSchematicFileBytes = Math.max(1, c.getLong("limits.max-schematic-file-mb", 32)) * 1024 * 1024;
        maxDecompressedBytes = Math.max(1, c.getLong("limits.max-decompressed-mb", 256)) * 1024 * 1024;
        maxAffectedChunks = clamp(c.getInt("limits.max-affected-chunks", 64), 1, 4096);
        maxSnapshotBlocks = Math.max(1, c.getLong("limits.max-recovery-snapshot-blocks", 1_200_000));
        maxRecoveryStorageBytes = Math.max(1, c.getLong("limits.max-recovery-storage-mb", 2048)) * 1024 * 1024;
        recoveryRetentionDays = clamp(c.getInt("recovery.retention-days", 14), 1, 3650);

        blockCrafting = c.getBoolean("blueprint-items.block-crafting", true);

        allowCommandBlocks = c.getBoolean("security.allow-command-blocks", false);
        allowContainerData = c.getBoolean("security.allow-container-data", false);
        allowSpawners = c.getBoolean("security.allow-spawners", false);
        stripSignCommands = c.getBoolean("security.strip-sign-commands", true);

        selftestEnabled = c.getBoolean("selftest.enabled", true);
    }

    public boolean lockOverlapping() {
        return lockOverlapping;
    }

    static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    public static <E extends Enum<E>> E parseEnum(Class<E> type, String value, E def) {
        if (value == null) {
            return def;
        }
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    static Color color(String value, Color def) {
        if (value == null) {
            return def;
        }
        String v = value.trim().toUpperCase(Locale.ROOT);
        if (v.startsWith("#") && v.length() == 7) {
            try {
                return Color.fromRGB(Integer.parseInt(v.substring(1), 16));
            } catch (NumberFormatException e) {
                return def;
            }
        }
        return switch (v) {
            case "GREEN" -> Color.LIME;
            case "DARK_GREEN" -> Color.GREEN;
            case "RED" -> Color.RED;
            case "YELLOW" -> Color.YELLOW;
            case "BLUE" -> Color.BLUE;
            case "AQUA", "CYAN" -> Color.AQUA;
            case "ORANGE" -> Color.ORANGE;
            case "WHITE" -> Color.WHITE;
            case "PURPLE" -> Color.PURPLE;
            default -> def;
        };
    }
}
