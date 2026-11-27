package dev.aponder.schemfoundry.placement;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.config.Settings.Alignment;
import java.util.ArrayList;
import java.util.List;

/** Resolves the base Y of SURFACE and BEDROCK placements from the real footprint columns. */
public final class ElevationResolver {
    /** Either a base Y (the Y the lowest schematic layer occupies) or a failure. */
    public record Result(int baseY, String failureCode, String failureMessage, List<BlockPosition> samples) {
        public boolean ok() {
            return failureCode == null;
        }

        static Result ok(int baseY) {
            return new Result(baseY, null, null, List.of());
        }

        static Result fail(String code, String msg, List<BlockPosition> samples) {
            return new Result(Integer.MIN_VALUE, code, msg, samples);
        }
    }

    private ElevationResolver() {
    }

    public static Result surface(ColumnSampler s, BlockBounds footprint, Alignment alignment, int maxVariance,
                                 double minSupport, int sampleLimit) {
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        long sum = 0;
        int count = 0;
        int[] heights = new int[footprint.sizeX() * footprint.sizeZ()];
        List<BlockPosition> unknown = new ArrayList<>();
        int i = 0;
        for (int x = footprint.minX(); x <= footprint.maxX(); x++) {
            for (int z = footprint.minZ(); z <= footprint.maxZ(); z++) {
                int h = s.surfaceY(x, z);
                heights[i++] = h;
                if (h == ColumnSampler.UNKNOWN) {
                    if (unknown.size() < sampleLimit) {
                        unknown.add(new BlockPosition(x, footprint.minY(), z));
                    }
                    continue;
                }
                min = Math.min(min, h);
                max = Math.max(max, h);
                sum += h;
                count++;
            }
        }
        if (!unknown.isEmpty()) {
            return Result.fail("SURFACE_UNKNOWN", "No supporting surface found under part of the footprint.", unknown);
        }
        if (max - min > maxVariance) {
            return Result.fail("SURFACE_UNEVEN", "The terrain under the footprint varies by " + (max - min)
                    + " blocks (allowed: " + maxVariance + ").", List.of());
        }
        int top = switch (alignment) {
            case HIGHEST -> max;
            case LOWEST -> min;
            case AVERAGE -> (int) Math.round((double) sum / count);
        };
        int base = top + 1;
        double support = supportRatio(s, footprint, base);
        if (support < minSupport) {
            return Result.fail("SURFACE_SUPPORT", String.format(java.util.Locale.ROOT,
                    "Only %.0f%% of the footprint is supported (required: %.0f%%).", support * 100, minSupport * 100),
                    List.of());
        }
        return Result.ok(base);
    }

    public static Result bedrock(ColumnSampler s, BlockBounds footprint, int scanHeight, boolean requireFoundation,
                                 int sampleLimit) {
        int max = Integer.MIN_VALUE;
        List<BlockPosition> missing = new ArrayList<>();
        for (int x = footprint.minX(); x <= footprint.maxX(); x++) {
            for (int z = footprint.minZ(); z <= footprint.maxZ(); z++) {
                int top = s.bedrockFloorTop(x, z, scanHeight);
                if (top == ColumnSampler.UNKNOWN) {
                    if (missing.size() < sampleLimit) {
                        missing.add(new BlockPosition(x, footprint.minY(), z));
                    }
                    continue;
                }
                max = Math.max(max, top);
            }
        }
        if (!missing.isEmpty()) {
            return Result.fail("NO_BEDROCK", "No lower bedrock floor exists under the whole footprint.", missing);
        }
        int base = max + 1;
        if (requireFoundation) {
            double support = supportRatio(s, footprint, base);
            if (support < 1.0) {
                return Result.fail("BEDROCK_SUPPORT", String.format(java.util.Locale.ROOT,
                        "The bedrock foundation is incomplete (%.0f%% supported).", support * 100), List.of());
            }
        }
        return Result.ok(base);
    }

    /** Fraction of footprint columns with a solid block directly below {@code baseY}. */
    public static double supportRatio(BlockSampler s, BlockBounds footprint, int baseY) {
        int supported = 0;
        int total = 0;
        for (int x = footprint.minX(); x <= footprint.maxX(); x++) {
            for (int z = footprint.minZ(); z <= footprint.maxZ(); z++) {
                total++;
                org.bukkit.Material m = s.material(x, baseY - 1, z);
                if (m != null && m.isSolid()) {
                    supported++;
                }
            }
        }
        return total == 0 ? 0 : (double) supported / total;
    }
}
