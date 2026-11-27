package dev.aponder.schemfoundry.preview.wireframe;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.preview.ParticleCompat;
import java.util.List;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * Player-only particle wireframe: 12 edges, 8 corners, footprint diagonals, front arrow, anchor marker and a
 * bounded set of conflict markers. Spacing adapts so a single update never exceeds the particle budget.
 */
public final class WireframeRenderer {
    private WireframeRenderer() {
    }

    /** Pure point budget computation; exposed for tests. */
    public static double spacing(BlockBounds b, double configured, int budget) {
        double length = 4.0 * (b.sizeX() + b.sizeY() + b.sizeZ());
        return Math.max(configured, length / Math.max(1, budget));
    }

    /** @return the number of particles sent */
    public static int render(Player player, BlockBounds b, int anchorX, int anchorY, int anchorZ, int frontX,
                             int frontZ, Color color, List<BlockPosition> conflicts, Settings s) {
        return render(player, b, anchorX, anchorY, anchorZ, frontX, frontZ, color, conflicts, s, s.wireMaxParticles);
    }

    /** @param budget particles allowed for this update (shrinks when many players preview at once) */
    public static int render(Player player, BlockBounds b, int anchorX, int anchorY, int anchorZ, int frontX,
                             int frontZ, Color color, List<BlockPosition> conflicts, Settings s, int budget) {
        Location eye = player.getEyeLocation();
        double maxSq = (double) s.wireMaxDistance * s.wireMaxDistance;
        budget = Math.max(24, budget);
        int reserved = (s.wireCorners ? 8 : 0) + (s.wireOrientation ? 8 : 0) + (s.wireAnchor ? 4 : 0)
                + (s.wireConflicts ? Math.min(conflicts.size(), s.wireMaxConflictMarkers) : 0);
        int edgeBudget = Math.max(24, budget - reserved - (s.wireFootprint ? budget / 8 : 0));
        double sp = spacing(b, s.wireSpacing, edgeBudget);
        double x0 = b.minX();
        double y0 = b.minY();
        double z0 = b.minZ();
        double x1 = b.maxX() + 1.0;
        double y1 = b.maxY() + 1.0;
        double z1 = b.maxZ() + 1.0;
        Counter c = new Counter(player, eye, maxSq, budget, s.wireParticleSize);
        double[][] corners = {
                {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1},
                {x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
        int[][] edges = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        for (int[] e : edges) {
            line(c, corners[e[0]], corners[e[1]], sp, color);
        }
        if (s.wireCorners) {
            for (double[] k : corners) {
                c.big(k[0], k[1], k[2], color);
            }
        }
        if (s.wireFootprint) {
            double fsp = Math.max(sp * 2, spacing(b, s.wireSpacing, Math.max(8, budget / 8)));
            line(c, corners[0], corners[2], fsp, color);
            line(c, corners[1], corners[3], fsp, color);
        }
        if (s.wireOrientation) {
            double cx = (x0 + x1) / 2;
            double cz = (z0 + z1) / 2;
            double reach = Math.max(1.5, (Math.abs(frontX) * (x1 - x0) + Math.abs(frontZ) * (z1 - z0)) / 2 + 1.5);
            line(c, new double[] {cx, y0 + 0.1, cz}, new double[] {cx + frontX * reach, y0 + 0.1, cz + frontZ * reach},
                    0.5, Color.WHITE);
        }
        if (s.wireAnchor) {
            for (int i = 0; i < 4; i++) {
                c.dot(anchorX + 0.5, anchorY + 0.25 * i, anchorZ + 0.5, Color.FUCHSIA);
            }
        }
        if (s.wireConflicts) {
            int n = 0;
            for (BlockPosition p : conflicts) {
                if (n++ >= s.wireMaxConflictMarkers) {
                    break;
                }
                c.big(p.x() + 0.5, p.y() + 0.5, p.z() + 0.5, Color.RED);
            }
        }
        return c.sent;
    }

    private static void line(Counter c, double[] a, double[] b, double spacing, Color color) {
        double dx = b[0] - a[0];
        double dy = b[1] - a[1];
        double dz = b[2] - a[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        int steps = Math.max(1, (int) Math.ceil(len / spacing));
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            if (!c.dot(a[0] + dx * t, a[1] + dy * t, a[2] + dz * t, color)) {
                return;
            }
        }
    }

    private static final class Counter {
        final Player player;
        final Location eye;
        final double maxSq;
        final int budget;
        final float size;
        int sent;

        Counter(Player player, Location eye, double maxSq, int budget, float size) {
            this.player = player;
            this.eye = eye;
            this.maxSq = maxSq;
            this.budget = budget;
            this.size = size;
        }

        boolean dot(double x, double y, double z, Color color) {
            return emit(x, y, z, color, size);
        }

        boolean big(double x, double y, double z, Color color) {
            return emit(x, y, z, color, size * 1.8f);
        }

        boolean emit(double x, double y, double z, Color color, float s) {
            if (sent >= budget) {
                return false;
            }
            double ddx = x - eye.getX();
            double ddy = y - eye.getY();
            double ddz = z - eye.getZ();
            if (ddx * ddx + ddy * ddy + ddz * ddz > maxSq) {
                return true;
            }
            ParticleCompat.dust(player, x, y, z, color, s);
            sent++;
            return true;
        }
    }
}
