package dev.aponder.schemfoundry.placement;

import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.config.Settings.CollisionPolicy;
import dev.aponder.schemfoundry.config.Settings.HazardPolicy;
import java.util.Set;
import org.bukkit.Material;

/** The collision / excavation policy applied to one validation. */
public record TerrainRules(CollisionPolicy policy, Set<Material> excavatable, Set<Material> replaceable,
                           boolean protectContainers, boolean protectSensitive, HazardPolicy fluids,
                           HazardPolicy gravity, int maxExcavation) {
    public static TerrainRules of(Settings s, boolean underground, int maxExcavation) {
        return new TerrainRules(underground ? s.undergroundPolicy : s.surfacePolicy, s.excavatable, s.replaceable,
                s.protectContainers, s.protectSensitive, s.fluidPolicy, s.gravityPolicy, maxExcavation);
    }
}
