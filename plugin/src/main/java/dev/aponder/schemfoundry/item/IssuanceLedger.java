package dev.aponder.schemfoundry.item;

import com.google.gson.JsonParseException;
import dev.aponder.schemfoundry.util.AtomicFiles;
import dev.aponder.schemfoundry.util.Json;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Authoritative server-side record of every issued blueprint token. A token can be reserved by at most
 * one deployment at a time and is only consumed when a deployment commits.
 *
 * <p>Storage: a snapshot ({@code issuance-ledger.json}) plus an append-only change log ({@code .log}). Each
 * mutation appends one small JSON line holding the token's new state and is forced to disk before the method
 * returns, so the cost of a change is independent of how many tokens exist. The log is folded into the snapshot
 * every {@value #COMPACT_EVERY} changes. If a write fails the change is undone in memory and an IOException is
 * thrown, so callers fail closed. Replaying absolute states makes recovery idempotent.
 */
public final class IssuanceLedger implements AutoCloseable {
    public enum State { ACTIVE, RESERVED, EXHAUSTED, REVOKED }

    public enum Status { OK, UNKNOWN, WRONG_BLUEPRINT, WRONG_OWNER, RESERVED, EXHAUSTED, REVOKED }

    static final int COMPACT_EVERY = 2000;

    public static final class TokenRecord {
        public String blueprintId;
        public String owner;
        public String issuedTo;
        public long issuedAt;
        /** 0 = unlimited */
        public int maxUses;
        public int used;
        public State state = State.ACTIVE;
        public String reservedBy;

        TokenRecord copy() {
            TokenRecord r = new TokenRecord();
            r.blueprintId = blueprintId;
            r.owner = owner;
            r.issuedTo = issuedTo;
            r.issuedAt = issuedAt;
            r.maxUses = maxUses;
            r.used = used;
            r.state = state;
            r.reservedBy = reservedBy;
            return r;
        }

        public int remaining() {
            return maxUses == 0 ? Integer.MAX_VALUE : Math.max(0, maxUses - used);
        }
    }

    static final class Data {
        int version = 2;
        Map<String, TokenRecord> tokens = new HashMap<>();
        Map<String, Map<String, Integer>> usage = new HashMap<>();
        Map<String, Map<String, Long>> lastUse = new HashMap<>();
    }

    /** One change-log line: the token's complete new state, plus the player's usage counters if they changed. */
    static final class Change {
        String t;
        TokenRecord r;
        String p;
        String b;
        Integer u;
        Long l;
    }

    private final Path file;
    private final Path logFile;
    private Data data = new Data();
    private FileChannel log;
    private int logLines;

    public IssuanceLedger(Path file) {
        this.file = file;
        this.logFile = file.resolveSibling(file.getFileName() + ".log");
    }

    public synchronized void load() throws IOException {
        data = new Data();
        if (Files.exists(file)) {
            try {
                Data d = Json.GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Data.class);
                if (d != null) {
                    data = d;
                }
            } catch (JsonParseException e) {
                throw new IOException("Issuance ledger " + file + " is corrupt: " + e.getMessage(), e);
            }
        }
        if (data.tokens == null) {
            data.tokens = new HashMap<>();
        }
        if (data.usage == null) {
            data.usage = new HashMap<>();
        }
        if (data.lastUse == null) {
            data.lastUse = new HashMap<>();
        }
        logLines = 0;
        if (Files.exists(logFile)) {
            List<String> lines = Files.readAllLines(logFile, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).trim();
                if (line.isEmpty()) {
                    continue;
                }
                Change c;
                try {
                    c = Json.GSON.fromJson(line, Change.class);
                } catch (JsonParseException e) {
                    if (i == lines.size() - 1) {
                        break; // a write interrupted by a crash: that change was never acknowledged
                    }
                    throw new IOException("Issuance ledger log " + logFile + " is corrupt at line " + (i + 1), e);
                }
                apply(c);
                logLines++;
            }
        }
        if (logLines >= COMPACT_EVERY) {
            compact();
        }
    }

    private void apply(Change c) {
        if (c.t != null) {
            if (c.r == null) {
                data.tokens.remove(c.t);
            } else {
                data.tokens.put(c.t, c.r);
            }
        }
        if (c.p != null && c.b != null) {
            if (c.u != null) {
                data.usage.computeIfAbsent(c.p, k -> new HashMap<>()).put(c.b, c.u);
            }
            if (c.l != null) {
                data.lastUse.computeIfAbsent(c.p, k -> new HashMap<>()).put(c.b, c.l);
            }
        }
    }

    private void append(Change c) throws IOException {
        if (log == null) {
            Files.createDirectories(logFile.toAbsolutePath().getParent());
            log = FileChannel.open(logFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    StandardOpenOption.APPEND);
        }
        String line = Json.COMPACT.toJson(c) + "\n";
        ByteBuffer buf = ByteBuffer.wrap(line.getBytes(StandardCharsets.UTF_8));
        while (buf.hasRemaining()) {
            log.write(buf);
        }
        log.force(false);
        logLines++;
    }

    /** Folds the change log into a fresh snapshot. */
    private void compact() throws IOException {
        AtomicFiles.writeString(file, Json.GSON.toJson(data));
        if (log != null) {
            log.close();
            log = null;
        }
        Files.deleteIfExists(logFile);
        logLines = 0;
    }

    /** Applies a change to one token (and optionally one player's usage) and persists it, or undoes it. */
    private void mutate(String token, String player, String blueprint, Runnable change) throws IOException {
        TokenRecord before = data.tokens.get(token);
        TokenRecord beforeCopy = before == null ? null : before.copy();
        Integer usageBefore = player == null ? null : data.usage.getOrDefault(player, Map.of()).get(blueprint);
        Long lastBefore = player == null ? null : data.lastUse.getOrDefault(player, Map.of()).get(blueprint);
        change.run();
        Change c = new Change();
        c.t = token;
        TokenRecord now = data.tokens.get(token);
        c.r = now == null ? null : now.copy();
        if (player != null) {
            c.p = player;
            c.b = blueprint;
            c.u = data.usage.getOrDefault(player, Map.of()).get(blueprint);
            c.l = data.lastUse.getOrDefault(player, Map.of()).get(blueprint);
        }
        try {
            append(c);
            if (logLines >= COMPACT_EVERY) {
                compact();
            }
        } catch (IOException e) {
            if (beforeCopy == null) {
                data.tokens.remove(token);
            } else {
                data.tokens.put(token, beforeCopy);
            }
            if (player != null) {
                restore(data.usage, player, blueprint, usageBefore);
                restore(data.lastUse, player, blueprint, lastBefore);
            }
            throw e;
        }
    }

    private static <V> void restore(Map<String, Map<String, V>> map, String player, String bp, V value) {
        if (value == null) {
            Map<String, V> m = map.get(player);
            if (m != null) {
                m.remove(bp);
            }
        } else {
            map.computeIfAbsent(player, k -> new HashMap<>()).put(bp, value);
        }
    }

    public synchronized void issue(UUID token, String blueprintId, UUID owner, UUID issuedTo, long issuedAt,
                                   int maxUses) throws IOException {
        mutate(token.toString(), null, null, () -> {
            TokenRecord r = new TokenRecord();
            r.blueprintId = blueprintId;
            r.owner = owner == null ? null : owner.toString();
            r.issuedTo = issuedTo == null ? null : issuedTo.toString();
            r.issuedAt = issuedAt;
            r.maxUses = maxUses;
            data.tokens.put(token.toString(), r);
        });
    }

    public synchronized TokenRecord get(UUID token) {
        TokenRecord r = data.tokens.get(token.toString());
        return r == null ? null : r.copy();
    }

    /** Validates that a token may start a new deployment by this player. */
    public synchronized Status check(UUID token, String blueprintId, UUID player) {
        TokenRecord r = data.tokens.get(token.toString());
        if (r == null) {
            return Status.UNKNOWN;
        }
        if (!r.blueprintId.equals(blueprintId)) {
            return Status.WRONG_BLUEPRINT;
        }
        if (r.owner != null && player != null && !r.owner.equals(player.toString())) {
            return Status.WRONG_OWNER;
        }
        return switch (r.state) {
            case ACTIVE -> r.remaining() > 0 ? Status.OK : Status.EXHAUSTED;
            case RESERVED -> Status.RESERVED;
            case EXHAUSTED -> Status.EXHAUSTED;
            case REVOKED -> Status.REVOKED;
        };
    }

    public synchronized Status reserve(UUID token, String blueprintId, UUID player, UUID deploymentId)
            throws IOException {
        Status st = check(token, blueprintId, player);
        if (st != Status.OK) {
            return st;
        }
        mutate(token.toString(), null, null, () -> {
            TokenRecord r = data.tokens.get(token.toString());
            r.state = State.RESERVED;
            r.reservedBy = deploymentId.toString();
        });
        return Status.OK;
    }

    /** Releases a reservation held by the given deployment (no-op otherwise). */
    public synchronized boolean release(UUID token, UUID deploymentId) throws IOException {
        TokenRecord r = data.tokens.get(token.toString());
        if (r == null || r.state != State.RESERVED || !deploymentId.toString().equals(r.reservedBy)) {
            return false;
        }
        mutate(token.toString(), null, null, () -> {
            r.state = State.ACTIVE;
            r.reservedBy = null;
        });
        return true;
    }

    /**
     * Consumes one use for the deployment holding the reservation. Returns false if this deployment does not hold
     * the reservation (for example because it was already redeemed).
     */
    public synchronized boolean redeem(UUID token, UUID deploymentId, UUID player, String blueprintId)
            throws IOException {
        TokenRecord r = data.tokens.get(token.toString());
        if (r == null) {
            return false;
        }
        if (r.state != State.RESERVED || !deploymentId.toString().equals(r.reservedBy)) {
            return false;
        }
        String p = player == null ? null : player.toString();
        mutate(token.toString(), p, blueprintId, () -> {
            r.used++;
            r.reservedBy = null;
            r.state = r.maxUses != 0 && r.used >= r.maxUses ? State.EXHAUSTED : State.ACTIVE;
            if (p != null) {
                data.usage.computeIfAbsent(p, k -> new HashMap<>()).merge(blueprintId, 1, Integer::sum);
                data.lastUse.computeIfAbsent(p, k -> new HashMap<>()).put(blueprintId, System.currentTimeMillis());
            }
        });
        return true;
    }

    public synchronized void revoke(UUID token) throws IOException {
        TokenRecord r = data.tokens.get(token.toString());
        if (r != null) {
            mutate(token.toString(), null, null, () -> {
                r.state = State.REVOKED;
                r.reservedBy = null;
            });
        }
    }

    /**
     * Startup safety net: a reservation whose deployment has no journal record (for example a crash between the
     * reservation and the first journal write) can never be reconciled, so it is released.
     *
     * @return number of reservations released
     */
    public synchronized int releaseOrphans(Set<String> knownDeploymentIds) throws IOException {
        int n = 0;
        for (Map.Entry<String, TokenRecord> e : List.copyOf(data.tokens.entrySet())) {
            TokenRecord r = e.getValue();
            if (r.state == State.RESERVED && (r.reservedBy == null || !knownDeploymentIds.contains(r.reservedBy))) {
                mutate(e.getKey(), null, null, () -> {
                    r.state = State.ACTIVE;
                    r.reservedBy = null;
                });
                n++;
            }
        }
        return n;
    }

    public synchronized int usage(UUID player, String blueprintId) {
        return data.usage.getOrDefault(player.toString(), Map.of()).getOrDefault(blueprintId, 0);
    }

    public synchronized long lastUse(UUID player, String blueprintId) {
        return data.lastUse.getOrDefault(player.toString(), Map.of()).getOrDefault(blueprintId, 0L);
    }

    public synchronized int size() {
        return data.tokens.size();
    }

    /** Folds the log into the snapshot and closes the log (on plugin disable). */
    @Override
    public synchronized void close() throws IOException {
        if (logLines > 0) {
            compact();
        } else if (log != null) {
            log.close();
            log = null;
        }
    }
}
