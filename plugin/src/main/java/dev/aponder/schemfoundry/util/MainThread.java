package dev.aponder.schemfoundry.util;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/** Hops work onto the server main thread from worker threads. */
public final class MainThread {
    private MainThread() {
    }

    public static <T> CompletableFuture<T> call(Plugin plugin, Supplier<T> task) {
        CompletableFuture<T> f = new CompletableFuture<>();
        if (Bukkit.isPrimaryThread()) {
            try {
                f.complete(task.get());
            } catch (Throwable t) {
                f.completeExceptionally(t);
            }
            return f;
        }
        if (!plugin.isEnabled()) {
            f.completeExceptionally(new IllegalStateException("Plugin is disabled"));
            return f;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                f.complete(task.get());
            } catch (Throwable t) {
                f.completeExceptionally(t);
            }
        });
        return f;
    }

    public static <T> T await(CompletableFuture<T> f, int seconds) throws Exception {
        try {
            return f.get(seconds, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof Exception ex) {
                throw ex;
            }
            throw new IllegalStateException(c);
        } catch (TimeoutException e) {
            throw new IllegalStateException("Timed out waiting for the main thread", e);
        }
    }
}
