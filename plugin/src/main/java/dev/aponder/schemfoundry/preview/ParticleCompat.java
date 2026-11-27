package dev.aponder.schemfoundry.preview;

import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.entity.Player;

/** Resolves the coloured dust particle across versions (REDSTONE before 1.20.5, DUST afterwards). */
public final class ParticleCompat {
    private static final Particle DUST = resolve();

    private ParticleCompat() {
    }

    private static Particle resolve() {
        for (String name : new String[] {"DUST", "REDSTONE"}) {
            try {
                Object v = Particle.class.getField(name).get(null);
                if (v instanceof Particle p) {
                    return p;
                }
            } catch (ReflectiveOperationException ignored) {
                // try the next name
            }
        }
        throw new IllegalStateException("No coloured dust particle available");
    }

    /** Sends one coloured particle to this player only. */
    public static void dust(Player player, double x, double y, double z, Color color, float size) {
        player.spawnParticle(DUST, x, y, z, 1, 0, 0, 0, 0, new Particle.DustOptions(color, size));
    }
}
