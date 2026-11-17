package dev.luminel.render;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Which blocks stop light only in part, and with what shape ({@link BlockShapes}), worked out once a state: those the
 * game's light engine asks the shape of, as slabs, stairs and snow, by that shape, and doors and trapdoors, which the
 * game's light passes, by their collision shape, so a closed one stops light and an open one lets it by. Doors and
 * trapdoors are known by class, so mods' own count too.
 */
final class ShapedBlocks {
    /** A block's edge in sixteenths, as shapes are held. */
    private static final int SIXTEENTHS = 16;

    private final BlockShapes shapes;
    private final Map<BlockState, Integer> states = new IdentityHashMap<>();

    ShapedBlocks(BlockShapes shapes) {
        this.shapes = shapes;
    }

    /** The name of the shape a block in that state stops light with, or {@link BlockShapes#NONE}. */
    int of(BlockState state) {
        if (!LightRules.shaped(state) && !closes(state)) {
            return BlockShapes.NONE;
        }
        return states.computeIfAbsent(state, this::workedOut);
    }

    /** Whether a block in that state is a door or trapdoor, whose collision shape is what stops light. */
    private static boolean closes(BlockState state) {
        return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock;
    }

    /** A state's shape, of its collision shape for a door or trapdoor, else as the light engine asks it. */
    private int workedOut(BlockState state) {
        if (Occluders.stopsLight(state)) {
            return BlockShapes.NONE;
        }
        VoxelShape shape = closes(state) ? state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
            : LightRules.shape(state);
        List<AABB> boxes = shape.toAabbs();
        byte[] sixteenths = new byte[boxes.size() * BlockShapes.BOX_BYTES];
        for (int box = 0; box < boxes.size(); box++) {
            AABB aabb = boxes.get(box);
            double[] corners = {aabb.minX, aabb.minY, aabb.minZ, aabb.maxX, aabb.maxY, aabb.maxZ};
            for (int at = 0; at < BlockShapes.BOX_BYTES; at++) {
                sixteenths[box * BlockShapes.BOX_BYTES + at] = (byte) Math.clamp(Math.round(corners[at] * SIXTEENTHS),
                    0, SIXTEENTHS);
            }
        }
        return shapes.nameOf(sixteenths);
    }
}
