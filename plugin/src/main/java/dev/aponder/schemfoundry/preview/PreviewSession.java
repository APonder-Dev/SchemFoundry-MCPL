package dev.aponder.schemfoundry.preview;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.api.model.PlacementView;
import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.api.model.ValidationReport;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.item.BlueprintItems;
import dev.aponder.schemfoundry.preview.ghost.GhostRenderer;
import dev.aponder.schemfoundry.schematic.LoadedSchematic;
import dev.aponder.schemfoundry.validation.ValidatedPlan;
import java.util.Optional;
import java.util.UUID;

/** Mutable per-player placement state. Accessed on the main thread only. */
public final class PreviewSession implements PlacementView {
    public final UUID playerId;
    public final BlueprintDefinition def;
    public final LoadedSchematic schematic;
    public final BlueprintItems.ItemData item;
    public UUID worldId;
    public int targetX;
    public int targetZ;
    public int targetY;
    public int customY;
    public boolean customYSet;
    public PlacementMode mode;
    public Rotation rotation = Rotation.NONE;
    public Settings.PreviewMode previewMode;
    public Settings.GhostStyle ghostStyle;
    public int layer;
    public boolean locked;
    public boolean targetKnown;
    public long revision;
    public long lastChangeTick;
    public long lastActivityMillis = System.currentTimeMillis();
    public final long createdMillis = System.currentTimeMillis();
    public boolean validating;
    public long validatingRevision = -1;
    public ValidatedPlan plan;
    public GhostRenderer ghost;
    public boolean ghostFallbackNotified;
    public boolean confirming;
    public boolean deploying;
    /** Spreads per-session work across ticks so sessions do not all run on the same tick. */
    public final int phase = java.util.concurrent.ThreadLocalRandom.current().nextInt(1 << 16);
    public String lastBar;
    public long lastBarTick;

    public PreviewSession(UUID playerId, BlueprintDefinition def, LoadedSchematic schematic,
                          BlueprintItems.ItemData item, UUID worldId, Settings settings) {
        this.playerId = playerId;
        this.def = def;
        this.schematic = schematic;
        this.item = item;
        this.worldId = worldId;
        this.mode = def.defaultMode;
        this.previewMode = def.allowGhost ? def.previewMode : Settings.PreviewMode.WIREFRAME;
        this.ghostStyle = settings.ghostDefaultStyle;
    }

    public void changed(long tick) {
        revision++;
        lastChangeTick = tick;
        lastActivityMillis = System.currentTimeMillis();
    }

    /** The current plan only if it was validated for exactly the current state. */
    public Optional<ValidatedPlan> currentPlan() {
        return plan != null && plan.revision() == revision ? Optional.of(plan) : Optional.empty();
    }

    @Override
    public UUID playerId() { return playerId; }

    @Override
    public String blueprintId() { return def.id; }

    @Override
    public UUID worldId() { return worldId; }

    @Override
    public PlacementMode mode() { return mode; }

    @Override
    public Rotation rotation() { return rotation; }

    @Override
    public BlockPosition anchor() {
        return currentPlan().map(ValidatedPlan::anchor).orElse(new BlockPosition(targetX, estimatedY(), targetZ));
    }

    public int estimatedY() {
        if (mode == PlacementMode.CUSTOM_Y) {
            return customY;
        }
        if (plan != null && plan.mode() == mode && plan.ax() == targetX && plan.az() == targetZ
                && plan.rotation() == rotation) {
            return plan.ay();
        }
        return targetY + 1;
    }

    @Override
    public BlockBounds bounds() {
        return currentPlan().map(ValidatedPlan::bounds).orElseGet(this::estimatedBounds);
    }

    /** Bounds from geometry alone (no validation), used for immediate feedback while moving. */
    public BlockBounds estimatedBounds() {
        int[] min = schematic.min();
        int[] max = schematic.max();
        int[] a = schematic.anchor();
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int rx : new int[] {min[0] - a[0], max[0] - a[0]}) {
            for (int rz : new int[] {min[2] - a[2], max[2] - a[2]}) {
                minX = Math.min(minX, rotation.rotateX(rx, rz));
                maxX = Math.max(maxX, rotation.rotateX(rx, rz));
                minZ = Math.min(minZ, rotation.rotateZ(rx, rz));
                maxZ = Math.max(maxZ, rotation.rotateZ(rx, rz));
            }
        }
        int y = estimatedY();
        return new BlockBounds(targetX + minX, y + min[1] - a[1], targetZ + minZ, targetX + maxX, y + max[1] - a[1],
                targetZ + maxZ);
    }

    @Override
    public Optional<ValidationReport> report() {
        return currentPlan().map(ValidatedPlan::report);
    }
}
