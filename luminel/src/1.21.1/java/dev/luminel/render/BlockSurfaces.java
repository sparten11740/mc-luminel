package dev.luminel.render;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How the game draws a block's surface, for {@link SurfaceColors}: its model's quads, an image's pixels, and the
 * color the game tints the block at a place.
 */
final class BlockSurfaces {
    /** The seed a model with several variants is asked its quads by. */
    private static final long SEED = 42L;

    private BlockSurfaces() {
    }

    /** Hands over the quads of a state's model, on every side and on none. */
    static void quads(BlockState state, SurfaceColors.Quads into) {
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        RandomSource random = RandomSource.create(SEED);
        for (Direction side : Direction.values()) {
            add(model.getQuads(state, side, random), into);
        }
        add(model.getQuads(state, null, random), into);
    }

    private static void add(List<BakedQuad> quads, SurfaceColors.Quads into) {
        for (BakedQuad quad : quads) {
            into.quad(quad.getDirection(), quad.getSprite(), quad.getTintIndex());
        }
    }

    /** The color the game tints a state's quads of that tint index at a place, 0xRRGGBB, or -1 for none. */
    static int tint(BlockState state, ClientLevel level, BlockPos pos, int tintIndex) {
        return Minecraft.getInstance().getBlockColors().getColor(state, level, pos, tintIndex);
    }

    /** An image's pixels, each 0xAARRGGBB, which 1.21.1 hands over with red and blue the other way round. */
    static int[] pixels(NativeImage image) {
        int[] pixels = image.getPixelsRGBA();
        for (int at = 0; at < pixels.length; at++) {
            pixels[at] = pixels[at] & 0xFF00FF00 | pixels[at] >> 16 & 0xFF | (pixels[at] & 0xFF) << 16;
        }
        return pixels;
    }

    /**
     * Something the game makes anew whenever it loads its models again, and only then: its missing model, which it
     * holds itself, where a mod may bake a block's anew at any time.
     */
    static Object models() {
        return Minecraft.getInstance().getModelManager().getMissingModel();
    }
}
