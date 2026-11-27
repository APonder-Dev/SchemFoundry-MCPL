package dev.aponder.schemfoundry.protection;

import dev.aponder.schemfoundry.api.protection.ProtectionProvider;
import dev.aponder.schemfoundry.api.protection.ProtectionQuery;
import dev.aponder.schemfoundry.api.protection.ProtectionResult;
import dev.aponder.schemfoundry.api.protection.ProtectionResult.Decision;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.util.AuditLog;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.entity.Player;

/**
 * Runs every applicable provider. All must ALLOW. Exceptions, UNKNOWN results and missing required
 * providers deny the placement (fail closed).
 */
public final class ProtectionService {
    public static final String BYPASS_PERMISSION = "schemfoundry.bypass.protection";

    private final Map<String, ProtectionProvider> providers = new ConcurrentHashMap<>();
    private final Logger log;
    private final AuditLog audit;
    private volatile Settings settings;

    public ProtectionService(Settings settings, Logger log, AuditLog audit) {
        this.settings = settings;
        this.log = log;
        this.audit = audit;
    }

    public void updateSettings(Settings settings) {
        this.settings = settings;
    }

    public void register(ProtectionProvider provider) {
        providers.put(provider.id().toLowerCase(Locale.ROOT), provider);
        log.info("Protection provider registered: " + provider.id());
    }

    public void unregister(String id) {
        providers.remove(id.toLowerCase(Locale.ROOT));
    }

    public Collection<ProtectionProvider> providers() {
        return List.copyOf(providers.values());
    }

    /** Main thread only. @return the first denial, or an ALLOW result */
    public ProtectionResult check(Player player, ProtectionQuery query) {
        Settings s = settings;
        if (!s.protectionEnabled) {
            return ProtectionResult.allow("disabled");
        }
        if (s.allowBypassPermission && player.hasPermission(BYPASS_PERMISSION)) {
            audit.record(player.getName(), "PROTECTION_BYPASS", "world=" + query.world().getName() + " bounds="
                    + query.bounds());
            return ProtectionResult.allow("bypass");
        }
        for (String required : s.requiredProviders) {
            if (!providers.containsKey(required)) {
                return ProtectionResult.deny(required, "Required protection provider '" + required
                        + "' is not available.", null);
            }
        }
        List<ProtectionResult> denials = new ArrayList<>();
        for (ProtectionProvider p : providers.values()) {
            ProtectionResult r;
            try {
                if (!p.isApplicable(query.world())) {
                    continue;
                }
                r = p.check(player, query);
            } catch (Throwable t) {
                log.log(Level.WARNING, "Protection provider " + p.id() + " failed; denying placement", t);
                r = ProtectionResult.deny(p.id(), "Land permissions could not be verified (" + p.id() + " error).", null);
            }
            if (r == null) {
                r = ProtectionResult.unknown(p.id(), "No decision returned.");
            }
            if (r.decision() == Decision.DENY || (r.decision() == Decision.UNKNOWN && s.denyUnknown)) {
                denials.add(r);
                break;
            }
        }
        return denials.isEmpty() ? ProtectionResult.allow("all") : denials.get(0);
    }
}
