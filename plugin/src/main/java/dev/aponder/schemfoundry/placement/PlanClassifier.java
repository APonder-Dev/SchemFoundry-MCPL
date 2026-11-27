package dev.aponder.schemfoundry.placement;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.model.ValidationIssue;
import dev.aponder.schemfoundry.config.Settings.CollisionPolicy;
import dev.aponder.schemfoundry.config.Settings.HazardPolicy;
import dev.aponder.schemfoundry.util.BlockPos;
import dev.aponder.schemfoundry.util.Materials;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;

/**
 * Classifies every cell a placement would modify against the current world state. Pure function of
 * (template, anchor, sampler, rules): the same code runs during preview validation and again against
 * the recovery snapshot immediately before the world is modified.
 */
public final class PlanClassifier {
    private PlanClassifier() {
    }

    private static final class Issues {
        final Map<String, String> messages = new LinkedHashMap<>();
        final Map<String, List<BlockPosition>> samples = new LinkedHashMap<>();
        final int limit;
        final List<BlockPosition> all = new ArrayList<>();

        Issues(int limit) {
            this.limit = limit;
        }

        void add(String code, String msg, int x, int y, int z) {
            messages.putIfAbsent(code, msg);
            List<BlockPosition> l = samples.computeIfAbsent(code, k -> new ArrayList<>());
            if (l.size() < limit) {
                l.add(new BlockPosition(x, y, z));
            }
            if (all.size() < limit * 4) {
                all.add(new BlockPosition(x, y, z));
            }
        }

        List<ValidationIssue> list() {
            List<ValidationIssue> out = new ArrayList<>();
            messages.forEach((code, msg) -> out.add(new ValidationIssue(code, msg, samples.get(code))));
            return out;
        }
    }

    public static Classification classify(PlacementTemplate t, int ax, int ay, int az, BlockSampler sampler,
                                          TerrainRules rules, int sampleLimit) {
        BlockBounds local = t.local();
        byte[] actions = new byte[t.volume()];
        Issues issues = new Issues(sampleLimit);
        Set<Long> chunks = new HashSet<>();
        long[] counts = new long[4];
        t.forEach((i, lx, ly, lz, kind) -> {
            if (kind == CellKind.NONE) {
                return;
            }
            int x = lx + ax;
            int y = ly + ay;
            int z = lz + az;
            Material cur = sampler.material(x, y, z);
            if (cur == null) {
                issues.add("UNLOADED", "Part of the area is not loaded and cannot be validated.", x, y, z);
                return;
            }
            byte action;
            if (Materials.isAir(cur)) {
                action = kind == CellKind.CLEAR ? CellAction.NONE : CellAction.PLACE;
            } else {
                String problem = problem(cur, rules);
                if (problem != null) {
                    issues.add(problem, message(problem), x, y, z);
                }
                action = kind == CellKind.CLEAR ? CellAction.BREAK : CellAction.REPLACE;
            }
            actions[i] = action;
            if (action != CellAction.NONE) {
                counts[action]++;
                chunks.add(BlockPos.chunkKey(x >> 4, z >> 4));
            }
        });
        checkShell(t, ax, ay, az, sampler, rules, issues);
        long excavations = counts[CellAction.BREAK] + counts[CellAction.REPLACE];
        if (excavations > rules.maxExcavation()) {
            issues.messages.put("EXCAVATION_LIMIT", "This blueprint would remove " + excavations
                    + " blocks; the limit is " + rules.maxExcavation() + ".");
            issues.samples.put("EXCAVATION_LIMIT", List.of());
        }
        return new Classification(actions, counts[CellAction.BREAK], counts[CellAction.PLACE],
                counts[CellAction.REPLACE], chunks, issues.list(), issues.all);
    }

    /** @return an issue code if the existing block may not be removed/replaced, else null */
    static String problem(Material cur, TerrainRules rules) {
        if (cur == Material.BEDROCK) {
            return "BEDROCK";
        }
        if (rules.protectContainers() && Materials.isContainer(cur)) {
            return "PROTECTED_CONTAINER";
        }
        if (rules.protectSensitive() && Materials.isSensitive(cur)) {
            return "PROTECTED_BLOCK";
        }
        if (Materials.isFluid(cur)) {
            return rules.fluids() == HazardPolicy.REJECT ? "FLUID" : null;
        }
        if (rules.replaceable().contains(cur)) {
            return null;
        }
        if (rules.policy() == CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN) {
            return rules.excavatable().contains(cur) ? null : "UNAUTHORIZED_TERRAIN";
        }
        return "COLLISION";
    }

    static String message(String code) {
        return switch (code) {
            case "BEDROCK" -> "Bedrock can never be removed.";
            case "PROTECTED_CONTAINER" -> "A container (chest, barrel, ...) is in the way.";
            case "PROTECTED_BLOCK" -> "A protected block prevents excavation.";
            case "FLUID" -> "Water or lava is inside the structure volume.";
            case "UNAUTHORIZED_TERRAIN" -> "A block that may not be excavated is in the way.";
            case "COLLISION" -> "This structure overlaps existing blocks.";
            default -> code;
        };
    }

    private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** Checks blocks just outside the volume for fluids that would flow in and gravity blocks that would fall. */
    private static void checkShell(PlacementTemplate t, int ax, int ay, int az, BlockSampler sampler,
                                   TerrainRules rules, Issues issues) {
        if (rules.fluids() == HazardPolicy.ALLOW && rules.gravity() == HazardPolicy.ALLOW) {
            return;
        }
        BlockBounds b = t.local();
        t.forEach((i, lx, ly, lz, kind) -> {
            boolean boundary = lx == b.minX() || lx == b.maxX() || ly == b.minY() || ly == b.maxY()
                    || lz == b.minZ() || lz == b.maxZ();
            if (!boundary) {
                return;
            }
            boolean finalOpen;
            if (kind == CellKind.CLEAR || kind == CellKind.PLACE_OTHER) {
                finalOpen = true;
            } else if (kind == CellKind.PLACE_SOLID) {
                finalOpen = false;
            } else {
                return; // untouched cell: no change to exposure
            }
            if (!finalOpen) {
                return;
            }
            for (int[] d : DIRS) {
                int nx = lx + d[0];
                int ny = ly + d[1];
                int nz = lz + d[2];
                if (b.contains(nx, ny, nz)) {
                    continue;
                }
                int wx = nx + ax;
                int wy = ny + ay;
                int wz = nz + az;
                Material m = sampler.material(wx, wy, wz);
                if (m == null) {
                    continue; // outside captured area (for example above the build limit)
                }
                if (rules.fluids() == HazardPolicy.REJECT && Materials.isFluid(m)) {
                    issues.add("FLUID_EXPOSURE", "Water or lava next to the excavation would flow into it.", wx, wy, wz);
                }
                if (d[1] == 1 && rules.gravity() == HazardPolicy.REJECT && Materials.isGravity(m)) {
                    issues.add("GRAVITY", "Sand or gravel above the excavation would fall into it.", wx, wy, wz);
                }
            }
        });
    }
}
