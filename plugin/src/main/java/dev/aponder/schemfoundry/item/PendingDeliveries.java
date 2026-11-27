package dev.aponder.schemfoundry.item;

import com.google.gson.reflect.TypeToken;
import dev.aponder.schemfoundry.util.AtomicFiles;
import dev.aponder.schemfoundry.util.Json;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Durable queue of items and refunds that could not be handed to a player immediately. */
public final class PendingDeliveries {
    public static final class Entry {
        public String type; // BLUEPRINT or REFUND
        public String blueprintId;
        public String token;
        public String owner;
        public long issuedAt;
        public double money;
        public int xpLevels;
        public Map<String, Integer> items = new HashMap<>();
        public String reason;
    }

    private static final Type TYPE = new TypeToken<Map<String, List<Entry>>>() { }.getType();
    private final Path file;
    private Map<String, List<Entry>> data = new HashMap<>();

    public PendingDeliveries(Path file) {
        this.file = file;
    }

    public synchronized void load() throws IOException {
        if (Files.exists(file)) {
            Map<String, List<Entry>> d = Json.GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), TYPE);
            data = d == null ? new HashMap<>() : new HashMap<>(d);
        }
    }

    public synchronized void add(UUID player, Entry entry) throws IOException {
        data.computeIfAbsent(player.toString(), k -> new ArrayList<>()).add(entry);
        AtomicFiles.writeString(file, Json.GSON.toJson(data, TYPE));
    }

    public synchronized List<Entry> peek(UUID player) {
        return List.copyOf(data.getOrDefault(player.toString(), List.of()));
    }

    /** Replaces the player's queue (after a partial delivery). */
    public synchronized void set(UUID player, List<Entry> remaining) throws IOException {
        if (remaining.isEmpty()) {
            data.remove(player.toString());
        } else {
            data.put(player.toString(), new ArrayList<>(remaining));
        }
        AtomicFiles.writeString(file, Json.GSON.toJson(data, TYPE));
    }

    public synchronized int count(UUID player) {
        return data.getOrDefault(player.toString(), List.of()).size();
    }
}
