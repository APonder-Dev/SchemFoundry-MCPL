package dev.aponder.schemfoundry.util;

import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;

/** Server-platform differences (Paper vs Spigot). Paper-only methods are only invoked after a runtime check. */
public final class Platform {
    private static final boolean ASYNC_CHUNKS = hasMethod(World.class, "getChunkAtAsync", int.class, int.class,
            boolean.class);

    private Platform() {
    }

    private static boolean hasMethod(Class<?> type, String name, Class<?>... params) {
        try {
            type.getMethod(name, params);
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    public static boolean isPaper() {
        return ASYNC_CHUNKS;
    }

    /**
     * Loads a chunk. Paper loads it asynchronously; Spigot loads it synchronously on the calling (main) thread,
     * which callers bound with {@code limits.max-affected-chunks}. Completes with null if the chunk is not
     * generated and {@code generate} is false.
     */
    public static CompletableFuture<Chunk> chunkAsync(World world, int x, int z, boolean generate) {
        if (ASYNC_CHUNKS) {
            return world.getChunkAtAsync(x, z, generate);
        }
        if (!Bukkit.isPrimaryThread()) {
            return CompletableFuture.failedFuture(new IllegalStateException("Chunk loading must run on the main thread"));
        }
        if (!generate && !world.isChunkGenerated(x, z)) {
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.completedFuture(world.getChunkAt(x, z));
    }
}
