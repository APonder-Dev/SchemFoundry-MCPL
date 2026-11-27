package dev.aponder.schemfoundry.api;

import org.bukkit.Bukkit;
import org.bukkit.plugin.RegisteredServiceProvider;

/** Convenience accessor for the registered {@link SchemFoundryApi}. */
public final class SchemFoundryProvider {
    private SchemFoundryProvider() {
    }

    /** @throws IllegalStateException if SchemFoundry is not enabled */
    public static SchemFoundryApi get() {
        RegisteredServiceProvider<SchemFoundryApi> rsp =
                Bukkit.getServicesManager().getRegistration(SchemFoundryApi.class);
        if (rsp == null) {
            throw new IllegalStateException("SchemFoundry is not enabled");
        }
        return rsp.getProvider();
    }
}
