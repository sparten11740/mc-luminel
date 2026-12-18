package dev.luminel.render;

import com.mojang.blaze3d.shaders.BlendMode;
//? if <1.21.1 {
/*import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
*///?}

/**
 * The blend mode the game's core shaders share, which applying a shader caches: source over on 1.20.1, none on 1.21.1.
 * Applied again after Luminel's shaders, whose modes may differ, as a different one cached has each later game shader
 * reset the blending its caller set, the vignette's too.
 */
final class GameBlend {
    //? if >=1.21.1 {
    private static final BlendMode GAME = new BlendMode();
    //?} else {
    /*private static final BlendMode GAME = new BlendMode(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
        GL14.GL_FUNC_ADD);
    *///?}

    private GameBlend() {
    }

    /** Caches the game's mode again; may change the blending, which the caller sets after. */
    static void restore() {
        GAME.apply();
    }
}
