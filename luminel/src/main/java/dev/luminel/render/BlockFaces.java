package dev.luminel.render;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The faces of a block that stop light whole though the block does not, for the occlusion grids: those the game's light
 * engine stops block light at ({@link LightRules}), on slabs, stairs and the like, and those of a door's or trapdoor's
 * collision shape, so a closed one stops light and an open one lets it by. A bit a face ({@link #face}), worked out
 * once a state; a block that stops light ({@link Occluders#stopsLight}) has none, as it stops light whole.
 */
final class BlockFaces {
    /** A block none of whose faces stops light whole. */
    static final int NONE = 0;
    /** Every face's bit. */
    static final int ALL = (1 << 6) - 1;

    /** Air, beside which a face is asked whether it stops light whole, and the six ways a face may face. */
    private final BlockState air = Blocks.AIR.defaultBlockState();
    private final Direction[] ways = Direction.values();
    private final Map<BlockState, Integer> states = new IdentityHashMap<>();

    /** The bit of a block's face, by its axis (0 x, 1 y, 2 z) and whether it faces that axis's positive way. */
    static int face(int axis, boolean positive) {
        return 1 << (axis * 2 + (positive ? 1 : 0));
    }

    /** The faces of a block in that state that stop light whole, a bit each. */
    int of(BlockState state) {
        if (!LightRules.shaped(state) && !closes(state)) {
            return NONE;
        }
        return states.computeIfAbsent(state, this::workedOut);
    }

    /** Whether a block in that state is a door or trapdoor, whose collision shape is what stops light. */
    private static boolean closes(BlockState state) {
        return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock;
    }

    /** A state's faces that stop light whole: of its collision shape for a door, else as the light engine asks. */
    private int workedOut(BlockState state) {
        if (Occluders.stopsLight(state)) {
            return NONE;
        }
        VoxelShape collision = closes(state) ? state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) : null;
        int faces = NONE;
        for (Direction way : ways) {
            boolean full = collision != null ? Block.isFaceFull(collision, way) : !LightRules.passes(state, air, way);
            faces |= full ? face(way.getAxis().ordinal(), way.getAxisDirection() == Direction.AxisDirection.POSITIVE)
                : NONE;
        }
        return faces;
    }
}
