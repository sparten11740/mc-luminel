package dev.luminel.render;

import net.minecraft.core.BlockPos;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * How the game's light engine lets block light through blocks on this version, for working out the block light
 * without the blocks lights stand in for ({@link LightWithout}): what a block gives off, how many levels light loses
 * entering it, and whether the faces two neighbours turn to each other stop it, as a slab's or a stair's full face
 * does. On 1.21.1 the game
 * asks a block's place for both; every block it is asked of answers from its state alone, so no place is given.
 */
public final class LightRules {
    private LightRules() {
    }

    /** The light a block in that state gives off, 0 to 15. */
    public static int emission(BlockState state) {
        return state.getLightEmission();
    }

    /** How many levels light loses entering a block in that state. */
    public static int dims(BlockState state) {
        return state.getLightBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    /** Whether a block in that state has a shape the engine asks when light passes its faces. */
    public static boolean shaped(BlockState state) {
        return state.canOcclude() && state.useShapeForLightOcclusion();
    }

    /** Whether light passes from a block to its neighbour that way, by the faces the two turn to each other. */
    public static boolean passes(BlockState from, BlockState to, Direction way) {
        return !Shapes.faceShapeOccludes(face(from, way), face(to, way.getOpposite()));
    }

    /** The part of a block's face that stops light, for a block the engine asks its shape of. */
    private static VoxelShape face(BlockState state, Direction way) {
        if (!shaped(state)) {
            return Shapes.empty();
        }
        return state.getFaceOcclusionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, way);
    }

    /**
     * How the dimension shades a block's face facing up or down, as the game shades the level's blocks; 26.1 moved it
     * from the level's shade by direction to its cardinal lighting.
     */
    public static float faceShade(ClientLevel level, boolean up) {
        return level.getShade(up ? Direction.UP : Direction.DOWN, true);
    }
}
