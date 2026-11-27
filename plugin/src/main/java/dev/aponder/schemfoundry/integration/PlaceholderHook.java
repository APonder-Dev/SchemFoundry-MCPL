package dev.aponder.schemfoundry.integration;

import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.preview.PreviewSession;
import dev.aponder.schemfoundry.validation.ValidatedPlan;
import java.util.Locale;
import java.util.Optional;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/**
 * PlaceholderAPI expansion ({@code %schemfoundry_<name>%}). Safe to call from any thread: it only reads
 * concurrent or synchronized state.
 *
 * <pre>
 * previewing                 true / false
 * session_blueprint          id of the previewed blueprint ("" if none)
 * session_mode               surface / customy / bedrock
 * session_rotation           0 / 90 / 180 / 270
 * session_status             valid / invalid / pending / none
 * session_reason             first validation issue, if invalid
 * active_deployments         deployments of this player still in progress
 * pending                    queued deliveries and refunds
 * blueprints                 number of registered blueprints
 * uses_&lt;blueprint&gt;            completed deployments of that blueprint by the player
 * cooldown_&lt;blueprint&gt;        seconds of cooldown left (0 if none)
 * </pre>
 */
public final class PlaceholderHook extends PlaceholderExpansion {
    private final SchemFoundryPlugin plugin;

    public PlaceholderHook(SchemFoundryPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "schemfoundry";
    }

    @Override
    public String getAuthor() {
        return "Anthony Ponder";
    }

    @Override
    @SuppressWarnings("deprecation")
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        String p = params.toLowerCase(Locale.ROOT);
        if (p.equals("blueprints")) {
            return String.valueOf(plugin.registry().all().size());
        }
        if (player == null) {
            return "";
        }
        Optional<PreviewSession> s = plugin.sessions().get(player.getUniqueId());
        switch (p) {
            case "previewing":
                return String.valueOf(s.isPresent());
            case "session_blueprint":
                return s.map(x -> x.def.id).orElse("");
            case "session_mode":
                return s.map(x -> x.mode.key()).orElse("");
            case "session_rotation":
                return s.map(x -> String.valueOf(x.rotation.degrees())).orElse("");
            case "session_status":
                return s.map(x -> x.currentPlan().map(pl -> pl.report().valid() ? "valid" : "invalid").orElse("pending"))
                        .orElse("none");
            case "session_reason":
                return s.flatMap(PreviewSession::currentPlan).map(ValidatedPlan::report)
                        .filter(r -> !r.valid() && !r.issues().isEmpty()).map(r -> r.issues().get(0).message()).orElse("");
            case "active_deployments":
                return String.valueOf(plugin.journal().activeCount(player.getUniqueId()));
            case "pending":
                return String.valueOf(plugin.pending().count(player.getUniqueId()));
            default:
                break;
        }
        if (p.startsWith("uses_")) {
            return String.valueOf(plugin.ledger().usage(player.getUniqueId(), p.substring(5)));
        }
        if (p.startsWith("cooldown_")) {
            Optional<BlueprintDefinition> def = plugin.registry().get(p.substring(9));
            if (def.isEmpty() || def.get().cooldownSeconds <= 0) {
                return "0";
            }
            long left = plugin.ledger().lastUse(player.getUniqueId(), def.get().id) + def.get().cooldownSeconds * 1000L
                    - System.currentTimeMillis();
            return String.valueOf(Math.max(0, (left + 999) / 1000));
        }
        return null;
    }
}
