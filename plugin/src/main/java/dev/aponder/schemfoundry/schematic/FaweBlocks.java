package dev.aponder.schemfoundry.schematic;

import com.sk89q.worldedit.extent.transform.BlockTransformExtent;
import com.sk89q.worldedit.math.transform.AffineTransform;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.block.BlockTypes;
import com.sk89q.worldedit.world.registry.BlockMaterial;
import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.placement.CellKind;
import java.util.function.UnaryOperator;

/** FAWE block helpers shared by the planner, the deployment engine and recovery. */
public final class FaweBlocks {
    private FaweBlocks() {
    }

    public static byte kind(BlockType type) {
        BlockMaterial mat = type.getMaterial();
        if (mat.isAir()) {
            return CellKind.CLEAR;
        }
        if (type == BlockTypes.STRUCTURE_VOID) {
            return CellKind.NONE;
        }
        return mat.isSolid() ? CellKind.PLACE_SOLID : CellKind.PLACE_OTHER;
    }

    /** Rotates block states (stairs, doors, ...) consistently with {@link Rotation}'s position math. */
    public static UnaryOperator<Object> rotator(Rotation rotation) {
        if (rotation == Rotation.NONE) {
            return UnaryOperator.identity();
        }
        AffineTransform transform = new AffineTransform().rotateY(-rotation.degrees());
        return block -> BlockTransformExtent.transform((BaseBlock) block, transform);
    }

    public static AffineTransform transform(Rotation rotation) {
        return new AffineTransform().rotateY(-rotation.degrees());
    }
}
