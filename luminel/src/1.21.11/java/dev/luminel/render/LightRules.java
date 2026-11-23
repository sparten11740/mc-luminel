package dev.luminel.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * How the game's light engine lets block light through blocks, for {@link LightWithout}: what a block gives off, how
 * much it dims light, whether the faces two neighbours turn to each other stop it, and whether the client holds a
 * chunk's light yet.
 */
public final class LightRules {
    private LightRules() {
    }

    /** The light a block in that state gives off, 0 to 15. */
    public static int emission(BlockState state) {
        return state.getLightEmission();
    }

    /** How many levels light loses entering a block in that state; 26.1 renamed it. */
    public static int dims(BlockState state) {
        //? if <26.1 {
        return state.getLightBlock();
        //?} else
        /*return state.getLightDampening();*/
    }

    /** Whether a block in that state has a shape the engine asks when light passes its faces. */
    public static boolean shaped(BlockState state) {
        return state.canOcclude() && state.useShapeForLightOcclusion();
    }

    /** Whether light passes from a block to its neighbour that way, by the faces the two turn to each other. */
    public static boolean passes(BlockState from, BlockState to, Direction way) {
        return !Shapes.faceShapeOccludes(face(from, way), face(to, way.getOpposite()));
    }

    /** The shape a block in that state stops light with, for a block the engine asks its shape of. */
    public static VoxelShape shape(BlockState state) {
        return state.getOcclusionShape();
    }

    /** The part of a block's face that stops light, for a block the engine asks its shape of. */
    private static VoxelShape face(BlockState state, Direction way) {
        if (!shaped(state)) {
            return Shapes.empty();
        }
        return state.getFaceOcclusionShape(way);
    }

    /** Whether the client's light engine holds the light of a chunk's column, which arrives after the chunk itself. */
    public static boolean lightOn(ClientLevel level, int chunkX, int chunkZ) {
        return level.getLightEngine().lightOnInColumn(SectionPos.getZeroNode(chunkX, chunkZ));
    }

    /** How the dimension shades a block's face facing up or down; 26.1 moved it to the level's cardinal lighting. */
    public static float faceShade(ClientLevel level, boolean up) {
        //? if <26.1 {
        return level.getShade(up ? Direction.UP : Direction.DOWN, true);
        //?} else
        /*return up ? level.cardinalLighting().up() : level.cardinalLighting().down();*/
    }
}
