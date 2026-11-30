package dev.aponder.schemfoundry.schematic;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BaseBlock;
import dev.aponder.schemfoundry.config.AnchorMode;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.util.Hashing;
import dev.aponder.schemfoundry.util.SafePaths;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import org.bukkit.Material;

/** Loads, validates, sanitizes and caches schematics from the managed schematic directory. */
public final class SchematicService {
    private static final Set<BuiltInClipboardFormat> ACCEPTED = Set.of(
            BuiltInClipboardFormat.SPONGE_V3_SCHEMATIC, BuiltInClipboardFormat.SPONGE_V2_SCHEMATIC,
            BuiltInClipboardFormat.SPONGE_V1_SCHEMATIC, BuiltInClipboardFormat.FAST_V3, BuiltInClipboardFormat.FAST_V2);

    private final Path directory;
    private final Logger log;
    private final Map<String, LoadedSchematic> cache = new ConcurrentHashMap<>();
    private volatile Settings settings;

    public SchematicService(Path directory, Settings settings, Logger log) {
        this.directory = directory;
        this.settings = settings;
        this.log = log;
    }

    public Path directory() {
        return directory;
    }

    public void updateSettings(Settings settings) {
        this.settings = settings;
        invalidateAll();
    }

    /** The cached schematic for a blueprint, or null if it has not been loaded yet (never blocks). */
    public LoadedSchematic cached(String blueprintId) {
        return cache.get(blueprintId);
    }

    /**
     * Replaced schematics may still be used by open preview sessions and running deployments, so they are not closed
     * immediately: they are retired and closed once no session could still hold them.
     */
    private record Retired(LoadedSchematic schematic, long since) {
    }

    private final java.util.List<Retired> retired = new java.util.ArrayList<>();

    private synchronized void retire(LoadedSchematic s) {
        if (s != null) {
            retired.add(new Retired(s, System.currentTimeMillis()));
        }
        long keep = (settings.sessionTimeoutSeconds + settings.maxDeploymentSeconds + 120L) * 1000L;
        long now = System.currentTimeMillis();
        retired.removeIf(r -> {
            if (now - r.since() > keep) {
                r.schematic().close();
                return true;
            }
            return false;
        });
    }

    /** Drops cached schematics (reload). Sessions keep their copy until they end. */
    public synchronized void invalidateAll() {
        cache.values().forEach(this::retire);
        cache.clear();
    }

    /** Closes everything (plugin disable). */
    public synchronized void closeAll() {
        cache.values().forEach(LoadedSchematic::close);
        cache.clear();
        retired.forEach(r -> r.schematic().close());
        retired.clear();
    }

    private static boolean fresh(LoadedSchematic cached, Path file) throws IOException {
        return cached != null && cached.file().equals(file) && Files.size(file) == cached.fileSize()
                && Files.getLastModifiedTime(file).toMillis() == cached.lastModified();
    }

    /**
     * Thread-safe; may block on file IO. Never call on the main thread for large files. Concurrent callers for the
     * same blueprint share one load.
     */
    public LoadedSchematic load(BlueprintDefinition def) throws SchematicException {
        Path file = resolve(def.schematic);
        try {
            LoadedSchematic cached = cache.get(def.id);
            if (fresh(cached, file)) {
                return cached;
            }
            synchronized (this) {
                cached = cache.get(def.id);
                if (fresh(cached, file)) {
                    return cached; // another thread loaded it while we waited
                }
                LoadedSchematic loaded = read(def.id, file, def.anchorMode, def.anchorOffset, policy(def),
                        entityPolicy(def));
                retire(cache.put(def.id, loaded));
                return loaded;
            }
        } catch (IOException e) {
            throw new SchematicException("Cannot read " + def.schematic + ": " + e.getMessage(), e);
        }
    }

    public SecurityPolicy policy(BlueprintDefinition def) {
        return new SecurityPolicy(def.allowCommandBlocks, def.allowSpawners, def.allowContainerData,
                settings.stripSignCommands);
    }

    public EntityPolicy entityPolicy(BlueprintDefinition def) {
        Settings s = settings;
        return new EntityPolicy(def.allowEntities, s.allowedEntities, s.maxSchematicEntities, def.allowContainerData);
    }

    /** Which schematic entities may be pasted. */
    public record EntityPolicy(boolean allow, java.util.Set<String> types, int max, boolean allowItemData) {
        public static EntityPolicy none() {
            return new EntityPolicy(false, java.util.Set.of(), 0, false);
        }
    }

    public Path resolve(String name) throws SchematicException {
        try {
            return SafePaths.resolve(directory, name);
        } catch (SecurityException e) {
            throw new SchematicException(e.getMessage(), e);
        }
    }

    /** Fully validates a schematic file. The caller owns (and must close) the result. */
    public LoadedSchematic read(String id, Path file, AnchorMode anchorMode, int[] anchorOffset, SecurityPolicy policy)
            throws SchematicException {
        return read(id, file, anchorMode, anchorOffset, policy, EntityPolicy.none());
    }

    public LoadedSchematic read(String id, Path file, AnchorMode anchorMode, int[] anchorOffset, SecurityPolicy policy,
                                EntityPolicy entities) throws SchematicException {
        Settings s = settings;
        if (!Files.isRegularFile(file)) {
            throw new SchematicException("Schematic file not found: " + directory.relativize(file));
        }
        long started = System.nanoTime();
        try {
            DecompressionGuard.check(file, s.maxSchematicFileBytes, s.maxDecompressedBytes);
        } catch (IOException e) {
            throw new SchematicException(e.getMessage(), e);
        }
        ClipboardFormat format = ClipboardFormats.findByFile(file.toFile());
        if (!(format instanceof BuiltInClipboardFormat builtIn) || !ACCEPTED.contains(builtIn)) {
            throw new SchematicException("Unsupported schematic format"
                    + (format == null ? "" : " (" + format.getName() + ")") + "; use a Sponge .schem file.");
        }
        Clipboard clipboard;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file));
             ClipboardReader reader = format.getReader(in)) {
            clipboard = reader.read();
        } catch (IOException | RuntimeException e) {
            throw new SchematicException("Schematic could not be parsed: " + e.getMessage(), e);
        }
        try {
            BlockVector3 dim = clipboard.getDimensions();
            int max = s.maxSchematicDimension;
            if (dim.x() > max || dim.y() > max || dim.z() > max) {
                throw new SchematicException("Schematic dimensions " + dim.x() + "x" + dim.y() + "x" + dim.z()
                        + " exceed the limit of " + max);
            }
            long volume = (long) dim.x() * dim.y() * dim.z();
            if (volume > s.maxSchematicVolume) {
                throw new SchematicException("Schematic volume " + volume + " exceeds the limit of " + s.maxSchematicVolume);
            }
            List<String> warnings = new ArrayList<>();
            Map<Integer, BaseBlock> sanitized = new HashMap<>();
            long nonAir = scan(clipboard, policy, warnings, sanitized);
            java.util.List<? extends com.sk89q.worldedit.entity.Entity> all = clipboard.getEntities();
            int entityCount = all.size();
            java.util.List<com.sk89q.worldedit.entity.Entity> paste = new java.util.ArrayList<>();
            int skipped = 0;
            for (com.sk89q.worldedit.entity.Entity e : all) {
                var state = e.getState();
                String type = state == null ? "" : state.getType().id();
                boolean itemData = state != null && state.getNbtReference() != null
                        && String.valueOf(state.getNbtReference().getValue()).contains("Item");
                if (entities.allow() && entities.types().contains(type) && (entities.allowItemData() || !itemData)
                        && paste.size() < entities.max()) {
                    paste.add(e);
                } else {
                    skipped++;
                }
            }
            if (entityCount > 0 && !entities.allow()) {
                warnings.add(entityCount + " entities in the schematic are ignored (entity pasting is disabled).");
            } else if (skipped > 0) {
                warnings.add(skipped + " schematic entities are not pasted (type not allowed, item data, or limit).");
            }
            int entities0 = entityCount;
            int[] anchor = anchor(clipboard, anchorMode, anchorOffset);
            String hash = Hashing.sha256(file);
            LoadedSchematic loaded = new LoadedSchematic(id, file, hash, Files.size(file),
                    Files.getLastModifiedTime(file).toMillis(), clipboard, anchor, nonAir, entities0, warnings, sanitized,
                    paste);
            if (s.debug) {
                log.info("Loaded schematic " + id + " (" + dim + ") in " + (System.nanoTime() - started) / 1_000_000 + " ms");
            }
            return loaded;
        } catch (SchematicException e) {
            clipboard.close();
            throw e;
        } catch (IOException | RuntimeException e) {
            clipboard.close();
            throw new SchematicException("Schematic validation failed: " + e.getMessage(), e);
        }
    }

    private static long scan(Clipboard clipboard, SecurityPolicy policy, List<String> warnings,
                             Map<Integer, BaseBlock> sanitized) throws SchematicException {
        BlockVector3 mn = clipboard.getMinimumPoint();
        BlockVector3 mx = clipboard.getMaximumPoint();
        int[] min = {mn.x(), mn.y(), mn.z()};
        int sizeX = mx.x() - mn.x() + 1;
        int sizeZ = mx.z() - mn.z() + 1;
        long nonAir = 0;
        int stripped = 0;
        Map<com.sk89q.worldedit.world.block.BlockType, Material> materials = new HashMap<>();
        for (int y = mn.y(); y <= mx.y(); y++) {
            for (int z = mn.z(); z <= mx.z(); z++) {
                for (int x = mn.x(); x <= mx.x(); x++) {
                    BaseBlock block = clipboard.getFullBlock(BlockVector3.at(x, y, z));
                    if (block.getBlockType().getMaterial().isAir()) {
                        continue;
                    }
                    if (block.getBlockType() == com.sk89q.worldedit.world.block.BlockTypes.STRUCTURE_VOID) {
                        continue; // "leave the world as it is" marker: never placed or excavated, so nothing to authorize
                    }
                    nonAir++;
                    Material m = materials.computeIfAbsent(block.getBlockType(), BukkitAdapter::adapt);
                    var nbt = block.getNbtReference();
                    boolean hasData = nbt != null;
                    String text = null;
                    if (hasData && Materials0.isSign(m)) {
                        text = String.valueOf(nbt.getValue());
                    }
                    switch (policy.decide(m, hasData, text)) {
                        case REJECT -> throw new SchematicException("Schematic contains a restricted block ("
                                + m.name().toLowerCase(java.util.Locale.ROOT) + " at " + x + "," + y + "," + z
                                + ") that this blueprint is not authorized to place.");
                        case STRIP_DATA -> {
                            sanitized.put(LoadedSchematic.localIndex(min, sizeX, sizeZ, x, y, z),
                                    block.toImmutableState().toBaseBlock());
                            stripped++;
                        }
                        case ALLOW -> {
                        }
                    }
                }
            }
        }
        if (stripped > 0) {
            warnings.add(stripped + " block entities had their data removed (containers / command-bearing signs).");
        }
        return nonAir;
    }

    private static final class Materials0 {
        static boolean isSign(Material m) {
            return dev.aponder.schemfoundry.util.Materials.isSign(m);
        }
    }

    static int[] anchor(Clipboard clipboard, AnchorMode mode, int[] offset) {
        BlockVector3 mn = clipboard.getMinimumPoint();
        BlockVector3 mx = clipboard.getMaximumPoint();
        BlockVector3 o = clipboard.getOrigin();
        int[] a = switch (mode) {
            case BASE_CENTER -> new int[] {mn.x() + (mx.x() - mn.x()) / 2, mn.y(), mn.z() + (mx.z() - mn.z()) / 2};
            case BASE_ORIGIN -> new int[] {o.x(), mn.y(), o.z()};
            case ORIGIN -> new int[] {o.x(), o.y(), o.z()};
        };
        return new int[] {a[0] + offset[0], a[1] + offset[1], a[2] + offset[2]};
    }
}
