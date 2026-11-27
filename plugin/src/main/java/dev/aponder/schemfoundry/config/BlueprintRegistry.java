package dev.aponder.schemfoundry.config;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/** Loads and edits blueprints.yml. Definitions are only changed by administrators. */
public final class BlueprintRegistry {
    private final File file;
    private final Logger log;
    private volatile Map<String, BlueprintDefinition> definitions = Map.of();
    private final Map<String, BlueprintDefinition> runtime = new LinkedHashMap<>();

    public BlueprintRegistry(File file, Logger log) {
        this.file = file;
        this.log = log;
    }

    /** @return load errors (one per invalid definition); valid definitions are still loaded */
    public synchronized List<String> load(Settings settings) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("blueprints");
        Map<String, BlueprintDefinition> loaded = new LinkedHashMap<>();
        java.util.ArrayList<String> errors = new java.util.ArrayList<>();
        if (root != null) {
            for (String id : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(id);
                if (s == null) {
                    continue;
                }
                try {
                    loaded.put(id, new BlueprintDefinition(id, s, settings));
                } catch (RuntimeException e) {
                    errors.add(id + ": " + e.getMessage());
                    log.warning("Blueprint '" + id + "' is invalid and was skipped: " + e.getMessage());
                }
            }
        }
        loaded.putAll(runtime);
        definitions = Collections.unmodifiableMap(loaded);
        return errors;
    }

    public Optional<BlueprintDefinition> get(String id) {
        return Optional.ofNullable(definitions.get(id));
    }

    public Collection<BlueprintDefinition> all() {
        return definitions.values();
    }

    /** Registers a non-persistent definition (used by the self-test). */
    public synchronized void putRuntime(BlueprintDefinition def) {
        runtime.put(def.id, def);
        Map<String, BlueprintDefinition> copy = new LinkedHashMap<>(definitions);
        copy.put(def.id, def);
        definitions = Collections.unmodifiableMap(copy);
    }

    public synchronized void removeRuntime(String id) {
        runtime.remove(id);
        Map<String, BlueprintDefinition> copy = new LinkedHashMap<>(definitions);
        copy.remove(id);
        definitions = Collections.unmodifiableMap(copy);
    }

    /** Adds a definition with default settings to blueprints.yml. */
    public synchronized void register(String id, String schematicFile, Settings settings) throws IOException {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        String base = "blueprints." + id;
        if (yaml.contains(base)) {
            throw new IllegalArgumentException("Blueprint '" + id + "' already exists");
        }
        yaml.set(base + ".enabled", true);
        yaml.set(base + ".schematic", schematicFile);
        yaml.set(base + ".item.material", "PAPER");
        yaml.set(base + ".item.name", "<gold>" + id + " Blueprint</gold>");
        yaml.set(base + ".item.lore", List.of("<gray>Right-click to preview placement."));
        yaml.set(base + ".consumption.single-use", true);
        yaml.save(file);
        load(settings);
    }

    public synchronized boolean unregister(String id, Settings settings) throws IOException {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        String base = "blueprints." + id;
        if (!yaml.contains(base)) {
            return false;
        }
        yaml.set(base, null);
        yaml.save(file);
        load(settings);
        return true;
    }
}
