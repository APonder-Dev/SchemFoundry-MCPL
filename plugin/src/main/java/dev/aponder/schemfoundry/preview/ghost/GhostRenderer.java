package dev.aponder.schemfoundry.preview.ghost;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.world.block.BaseBlock;
import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.config.Settings.GhostStyle;
import dev.aponder.schemfoundry.placement.CellAction;
import dev.aponder.schemfoundry.placement.CellKind;
import dev.aponder.schemfoundry.placement.PlacementTemplate;
import dev.aponder.schemfoundry.util.BlockPos;
import dev.aponder.schemfoundry.validation.ValidatedPlan;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

/**
 * Client-side ghost of a validated plan, sent with {@link Player#sendBlockChange}. The server world is never
 * modified. Updates are diffed and budgeted per tick; restoration always sends the block currently in the
 * world (never a cached copy), so legitimate changes made during the preview are respected. Collision and
 * physics are unaffected because the server never sees these blocks.
 */
public final class GhostRenderer {
    private final Player player;
    private final World world;
    private final Map<Long, BlockData> shown = new HashMap<>();
    private Map<Long, BlockData> desired = new HashMap<>();
    private final ArrayDeque<Long> sendQueue = new ArrayDeque<>();
    private final ArrayDeque<Long> restoreQueue = new ArrayDeque<>();
    private long lastFullSendTick;

    public GhostRenderer(Player player, World world) {
        this.player = player;
        this.world = world;
    }

    /** Pre-computed ghost cells of a template for one style (relative to the anchor). */
    private record Cells(int[] x, int[] y, int[] z, BlockData[] data) {
    }

    /** Ghost cells are computed once per (template, style, layer) instead of on every validation. Main thread. */
    private static final Map<PlacementTemplate, Map<String, Cells>> CACHE = new java.util.WeakHashMap<>();

    private static Cells cells(PlacementTemplate t, GhostStyle style, int layer) {
        String key = style == GhostStyle.LAYER ? "LAYER:" + layer : style.name();
        return CACHE.computeIfAbsent(t, k -> new HashMap<>()).computeIfAbsent(key, k -> {
            BlockBounds l = t.local();
            java.util.ArrayList<int[]> pos = new java.util.ArrayList<>();
            java.util.ArrayList<BlockData> data = new java.util.ArrayList<>();
            Map<String, BlockData> dataCache = new HashMap<>();
            t.forEach((i, lx, ly, lz, kind) -> {
                if (!CellKind.isPlace(kind)) {
                    return;
                }
                if (style == GhostStyle.LAYER && ly - l.minY() != layer) {
                    return;
                }
                if (style == GhostStyle.SIMPLIFIED && !hull(t, lx, ly, lz)) {
                    return;
                }
                BaseBlock block = (BaseBlock) t.target(i);
                pos.add(new int[] {lx, ly, lz});
                data.add(dataCache.computeIfAbsent(block.toImmutableState().getAsString(),
                        k2 -> BukkitAdapter.adapt(block.toImmutableState())));
            });
            int n = pos.size();
            int[] xs = new int[n];
            int[] ys = new int[n];
            int[] zs = new int[n];
            for (int i = 0; i < n; i++) {
                xs[i] = pos.get(i)[0];
                ys[i] = pos.get(i)[1];
                zs[i] = pos.get(i)[2];
            }
            return new Cells(xs, ys, zs, data.toArray(new BlockData[0]));
        });
    }

    /** Computes the desired fake-block set. @return false if the plan exceeds the ghost limits (use wireframe) */
    public boolean target(ValidatedPlan plan, GhostStyle style, int layer, Settings s) {
        PlacementTemplate t = plan.template();
        if (t == null) {
            return false;
        }
        Map<Long, BlockData> next = new HashMap<>();
        Location eye = player.getEyeLocation();
        double maxSq = (double) s.ghostMaxDistance * s.ghostMaxDistance;
        Set<Long> chunks = new HashSet<>();
        // Fake blocks are solid on the client: never draw one where the player's own body is.
        org.bukkit.util.BoundingBox body = player.getBoundingBox().expand(0.3);
        if (style == GhostStyle.CUTAWAY) {
            return cutaway(plan, t, eye, maxSq, chunks, body, next, s) && apply(next);
        }
        Cells c = cells(t, style, layer);
        for (int i = 0; i < c.x().length; i++) {
            int x = c.x()[i] + plan.ax();
            int y = c.y()[i] + plan.ay();
            int z = c.z()[i] + plan.az();
            if (!visible(x, y, z, eye, maxSq, body)) {
                continue;
            }
            chunks.add(BlockPos.chunkKey(x >> 4, z >> 4));
            if (next.size() >= s.ghostMaxBlocks || chunks.size() > s.ghostMaxChunks) {
                return false;
            }
            next.put(BlockPos.pack(x, y, z), c.data()[i]);
        }
        return apply(next);
    }

    private boolean visible(int x, int y, int z, Location eye, double maxSq, org.bukkit.util.BoundingBox body) {
        double dx = x + 0.5 - eye.getX();
        double dy = y + 0.5 - eye.getY();
        double dz = z + 0.5 - eye.getZ();
        if (dx * dx + dy * dy + dz * dz > maxSq || !world.isChunkLoaded(x >> 4, z >> 4)) {
            return false;
        }
        return !body.overlaps(new org.bukkit.util.BoundingBox(x, y, z, x + 1, y + 1, z + 1));
    }

    /** Cutaway depends on what each plan excavates, so it is computed per plan. */
    private boolean cutaway(ValidatedPlan plan, PlacementTemplate t, Location eye, double maxSq, Set<Long> chunks,
                            org.bukkit.util.BoundingBox body, Map<Long, BlockData> next, Settings s) {
        byte[] actions = plan.classification() == null ? null : plan.classification().actions();
        Map<String, BlockData> dataCache = new HashMap<>();
        BlockData air = Material.AIR.createBlockData();
        boolean[] overflow = {false};
        t.forEach((i, lx, ly, lz, kind) -> {
            if (overflow[0]) {
                return;
            }
            boolean place = CellKind.isPlace(kind);
            boolean cut = kind == CellKind.CLEAR && actions != null && actions[i] == CellAction.BREAK;
            if (!place && !cut) {
                return;
            }
            int x = lx + plan.ax();
            int y = ly + plan.ay();
            int z = lz + plan.az();
            if (!visible(x, y, z, eye, maxSq, body)) {
                return;
            }
            chunks.add(BlockPos.chunkKey(x >> 4, z >> 4));
            if (next.size() >= s.ghostMaxBlocks || chunks.size() > s.ghostMaxChunks) {
                overflow[0] = true;
                return;
            }
            BlockData data = air;
            if (place) {
                BaseBlock block = (BaseBlock) t.target(i);
                data = dataCache.computeIfAbsent(block.toImmutableState().getAsString(),
                        k -> BukkitAdapter.adapt(block.toImmutableState()));
            }
            next.put(BlockPos.pack(x, y, z), data);
        });
        return !overflow[0];
    }

    private boolean apply(Map<Long, BlockData> next) {
        desired = next;
        sendQueue.clear();
        restoreQueue.clear();
        for (Map.Entry<Long, BlockData> e : desired.entrySet()) {
            if (!e.getValue().equals(shown.get(e.getKey()))) {
                sendQueue.add(e.getKey());
            }
        }
        for (Long key : shown.keySet()) {
            if (!desired.containsKey(key)) {
                restoreQueue.add(key);
            }
        }
        return true;
    }

    private static boolean hull(PlacementTemplate t, int x, int y, int z) {
        return !CellKind.isPlace(t.cellAt(x + 1, y, z)) || !CellKind.isPlace(t.cellAt(x - 1, y, z))
                || !CellKind.isPlace(t.cellAt(x, y + 1, z)) || !CellKind.isPlace(t.cellAt(x, y - 1, z))
                || !CellKind.isPlace(t.cellAt(x, y, z + 1)) || !CellKind.isPlace(t.cellAt(x, y, z - 1));
    }

    /** Sends at most {@code budget} block updates this tick. */
    public void tick(long tick, Settings s) {
        int start = s.ghostUpdatesPerTick;
        int budget = start;
        try {
            tickBudget(tick, s, budget);
        } finally {
            dev.aponder.schemfoundry.util.PerfStats.ghostUpdates(start - remaining);
        }
    }

    private int remaining;

    private void tickBudget(long tick, Settings s, int budget) {
        while (budget > 0 && !restoreQueue.isEmpty()) {
            long key = restoreQueue.poll();
            if (shown.remove(key) != null) {
                restore(key);
                budget--;
            }
        }
        while (budget > 0 && !sendQueue.isEmpty()) {
            long key = sendQueue.poll();
            BlockData d = desired.get(key);
            if (d != null) {
                player.sendBlockChange(loc(key), d);
                shown.put(key, d);
                budget--;
            }
        }
        remaining = budget;
        // Clients drop fake blocks when chunks are resent; periodically re-send the full set (budgeted).
        if (sendQueue.isEmpty() && restoreQueue.isEmpty() && tick - lastFullSendTick >= s.ghostResendTicks) {
            lastFullSendTick = tick;
            sendQueue.addAll(desired.keySet());
        }
    }

    private void restore(long key) {
        Location l = loc(key);
        if (world.isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) {
            player.sendBlockChange(l, l.getBlock().getBlockData());
        }
    }

    private Location loc(long key) {
        return new Location(world, BlockPos.x(key), BlockPos.y(key), BlockPos.z(key));
    }

    /** Restores every faked position immediately using the current real blocks. */
    public void clear() {
        if (player.isOnline() && player.getWorld().equals(world) && Bukkit.isPrimaryThread()) {
            for (long key : shown.keySet()) {
                restore(key);
            }
        }
        shown.clear();
        desired = new HashMap<>();
        sendQueue.clear();
        restoreQueue.clear();
    }

    public int shownCount() {
        return shown.size();
    }

    public boolean isShown(int x, int y, int z) {
        return shown.containsKey(BlockPos.pack(x, y, z));
    }
}
