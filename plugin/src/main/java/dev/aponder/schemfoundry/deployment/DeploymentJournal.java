package dev.aponder.schemfoundry.deployment;

import dev.aponder.schemfoundry.api.model.DeploymentState;
import dev.aponder.schemfoundry.api.model.DeploymentView;
import dev.aponder.schemfoundry.util.AtomicFiles;
import dev.aponder.schemfoundry.util.Json;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Durable per-deployment JSON records (deployments/&lt;id&gt;.json). Every state transition is written with an
 * atomic replace before the next stage begins, so after a crash the last durable stage is known.
 */
public final class DeploymentJournal {
    private final Path dir;
    private final Logger log;
    private final Map<UUID, DeploymentRecord> records = new ConcurrentHashMap<>();

    public DeploymentJournal(Path dir, Logger log) {
        this.dir = dir;
        this.log = log;
    }

    public void load() throws IOException {
        Files.createDirectories(dir);
        records.clear();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*.json")) {
            for (Path f : files) {
                try {
                    DeploymentRecord r = Json.GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8),
                            DeploymentRecord.class);
                    if (r == null || r.id == null || r.bounds == null || r.bounds.length != 6) {
                        log.warning("Ignoring malformed deployment record " + f.getFileName());
                        continue;
                    }
                    if (r.format > DeploymentRecord.FORMAT) {
                        log.warning("Deployment record " + f.getFileName() + " uses a newer format (" + r.format
                                + "); it is loaded read-only and will not be recovered automatically.");
                    }
                    records.put(r.uuid(), r);
                } catch (RuntimeException e) {
                    log.warning("Ignoring unreadable deployment record " + f.getFileName() + ": " + e.getMessage());
                }
            }
        }
    }

    public void create(DeploymentRecord r) throws IOException {
        r.createdAt = System.currentTimeMillis();
        addTransition(r, r.state, "created");
        records.put(r.uuid(), r);
        save(r);
    }

    public void transition(DeploymentRecord r, DeploymentState state, String note) throws IOException {
        synchronized (r) {
            r.state = state;
            if (state == DeploymentState.COMPLETED || state == DeploymentState.ROLLED_BACK
                    || state == DeploymentState.CANCELLED) {
                r.completedAt = System.currentTimeMillis();
            }
            addTransition(r, state, note);
            save(r);
        }
    }

    /** Transition that must not throw (used on failure paths); logs severely if persistence fails. */
    public void transitionQuietly(DeploymentRecord r, DeploymentState state, String note) {
        try {
            transition(r, state, note);
        } catch (IOException e) {
            log.severe("Could not persist deployment " + r.id + " -> " + state + ": " + e.getMessage());
        }
    }

    public void save(DeploymentRecord r) throws IOException {
        synchronized (r) {
            r.updatedAt = System.currentTimeMillis();
            AtomicFiles.writeString(dir.resolve(r.id + ".json"), Json.GSON.toJson(r));
        }
    }

    public void saveQuietly(DeploymentRecord r) {
        try {
            save(r);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void addTransition(DeploymentRecord r, DeploymentState state, String note) {
        DeploymentRecord.Transition t = new DeploymentRecord.Transition();
        t.state = state;
        t.at = System.currentTimeMillis();
        t.note = note;
        r.transitions.add(t);
    }

    /** Moves finished records older than the retention period to deployments/archive/. @return records moved */
    public int archiveOlderThan(int days) {
        long cutoff = System.currentTimeMillis() - days * 86_400_000L;
        Path archive = dir.resolve("archive");
        int moved = 0;
        for (DeploymentRecord r : List.copyOf(records.values())) {
            boolean finished = r.state == DeploymentState.COMPLETED || r.state == DeploymentState.ROLLED_BACK
                    || r.state == DeploymentState.CANCELLED;
            long when = r.completedAt > 0 ? r.completedAt : r.updatedAt;
            if (!finished || when <= 0 || when >= cutoff) {
                continue;
            }
            try {
                Files.createDirectories(archive);
                Files.move(dir.resolve(r.id + ".json"), archive.resolve(r.id + ".json"),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                records.remove(r.uuid());
                moved++;
            } catch (IOException e) {
                log.warning("Could not archive deployment record " + r.id + ": " + e.getMessage());
            }
        }
        return moved;
    }

    public Optional<DeploymentRecord> get(UUID id) {
        return Optional.ofNullable(records.get(id));
    }

    /** Resolves a full UUID or a unique prefix of at least 6 characters. */
    public Optional<DeploymentRecord> find(String idOrPrefix) {
        try {
            return get(UUID.fromString(idOrPrefix));
        } catch (IllegalArgumentException ignored) {
            // prefix lookup
        }
        if (idOrPrefix.length() < 6) {
            return Optional.empty();
        }
        List<DeploymentRecord> matches = records.values().stream().filter(r -> r.id.startsWith(idOrPrefix)).toList();
        return matches.size() == 1 ? Optional.of(matches.get(0)) : Optional.empty();
    }

    public Collection<DeploymentRecord> all() {
        return records.values();
    }

    public List<DeploymentView> history(int limit) {
        List<DeploymentRecord> sorted = new ArrayList<>(records.values());
        sorted.sort(Comparator.comparingLong((DeploymentRecord r) -> r.createdAt).reversed());
        return sorted.stream().limit(Math.max(0, limit)).map(DeploymentRecord::view).toList();
    }

    public long activeCount() {
        return records.values().stream().filter(r -> !r.state.isTerminal() && r.state != DeploymentState.FAILED).count();
    }

    public long activeCount(UUID player) {
        String p = player.toString();
        return records.values().stream()
                .filter(r -> p.equals(r.playerId) && !r.state.isTerminal() && r.state != DeploymentState.FAILED).count();
    }
}
