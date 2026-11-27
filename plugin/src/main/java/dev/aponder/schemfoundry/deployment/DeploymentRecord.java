package dev.aponder.schemfoundry.deployment;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.model.DeploymentState;
import dev.aponder.schemfoundry.api.model.DeploymentView;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.economy.Charge;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Persistent deployment journal entry (format version 1). Mutated only through {@link DeploymentJournal}. */
public final class DeploymentRecord {
    public static final int FORMAT = 1;

    public static final class Transition {
        public DeploymentState state;
        public long at;
        public String note;
    }

    public int format = FORMAT;
    public String id;
    public String playerId;
    public String playerName;
    public String blueprintId;
    public String token;
    public String schematicFile;
    public String schematicHash;
    public String worldId;
    public String worldName;
    public int ax;
    public int ay;
    public int az;
    public Rotation rotation;
    public PlacementMode mode;
    public boolean excavate;
    public int clearance;
    public int[] bounds;
    public DeploymentState state = DeploymentState.CREATED;
    public long createdAt;
    public long updatedAt;
    public long completedAt;
    public String error = "";
    /** NONE, RESERVED, REDEEMED, RELEASED, REFUNDED */
    public String redemption = "NONE";
    public long excavations;
    public long placements;
    public long replacements;
    public long restored;
    public long conflicts;
    public long verifyMismatches;
    public Charge charge = Charge.NONE;
    public boolean chargeRefunded;
    public List<Transition> transitions = new ArrayList<>();
    /** Entity UUIDs present in the area before construction; anything else of a pasted type is ours. */
    public List<String> preEntities = new ArrayList<>();
    public int entitiesPasted;
    public int layersBuilt;
    /** Stage durations in milliseconds (snapshot, classify, revalidate-main, excavate, paste, entities, verify, commit-main). */
    public java.util.Map<String, Long> timings = new java.util.LinkedHashMap<>();

    public UUID uuid() {
        return UUID.fromString(id);
    }

    public UUID tokenUuid() {
        return token == null ? null : UUID.fromString(token);
    }

    public UUID playerUuid() {
        return playerId == null ? null : UUID.fromString(playerId);
    }

    public UUID worldUuid() {
        return UUID.fromString(worldId);
    }

    public BlockBounds boundsValue() {
        return new BlockBounds(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5]);
    }

    public DeploymentView view() {
        return new DeploymentView(uuid(), playerUuid(), playerName, blueprintId, tokenUuid(), schematicHash, worldUuid(),
                worldName, new BlockPosition(ax, ay, az), rotation, mode, boundsValue(), state, createdAt, completedAt,
                error, redemption);
    }
}
