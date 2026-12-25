package dev.luminel.render;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
//? if <26.1 {
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModelPart;
//?} else {
/*import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
*///?}

/**
 * How the game draws a block's surface, for {@link SurfaceColors}: its model's quads, an image's pixels, and the
 * color the game tints the block at a place. 26.1 moved the models, their quads' sprites and the tints.
 */
final class BlockSurfaces {
    /** The seed a model with several variants is asked its parts by. */
    private static final long SEED = 42L;

    private BlockSurfaces() {
    }

    /** Hands over the quads of a state's model, on every side and on none. */
    static void quads(BlockState state, SurfaceColors.Quads into) {
        RandomSource random = RandomSource.create(SEED);
        //? if <26.1 {
        List<BlockModelPart> parts = new ArrayList<>();
        Minecraft.getInstance().getBlockRenderer().getBlockModel(state).collectParts(random, parts);
        for (BlockModelPart part : parts) {
        //?} else {
        /*List<BlockStateModelPart> parts = new ArrayList<>();
        Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state).collectParts(random, parts);
        for (BlockStateModelPart part : parts) {
        *///?}
            for (Direction side : Direction.values()) {
                add(part.getQuads(side), into);
            }
            add(part.getQuads(null), into);
        }
    }

    private static void add(List<BakedQuad> quads, SurfaceColors.Quads into) {
        for (BakedQuad quad : quads) {
            //? if <26.1 {
            into.quad(quad.direction(), quad.sprite(), quad.tintIndex());
            //?} else
            /*into.quad(quad.direction(), quad.materialInfo().sprite(), quad.materialInfo().tintIndex());*/
        }
    }

    /** The color the game tints a state's quads of that tint index at a place, 0xRRGGBB, or -1 for none. */
    static int tint(BlockState state, ClientLevel level, BlockPos pos, int tintIndex) {
        //? if <26.1 {
        return Minecraft.getInstance().getBlockColors().getColor(state, level, pos, tintIndex);
        //?} else {
        /*BlockTintSource source = Minecraft.getInstance().getBlockColors().getTintSource(state, tintIndex);
        return source == null ? -1 : source.colorInWorld(state, level, pos);
        *///?}
    }

    /** An image's pixels, each 0xAARRGGBB. */
    static int[] pixels(NativeImage image) {
        return image.getPixels();
    }

    /**
     * Something the game makes anew whenever it loads its models again, and only then: before 26.1 its missing model,
     * which it holds itself, where a mod may bake a block's anew at any time.
     */
    static Object models() {
        //? if <26.1 {
        return Minecraft.getInstance().getModelManager().getMissingBlockStateModel();
        //?} else
        /*return Minecraft.getInstance().getModelManager().getBlockStateModelSet();*/
    }
}
