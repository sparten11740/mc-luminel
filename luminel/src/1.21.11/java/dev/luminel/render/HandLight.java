package dev.luminel.render;

import com.mojang.blaze3d.textures.GpuTextureView;

/**
 * The lights on the first-person hand and what it holds from 1.21.11: once a frame's lights are drawn, the game draws
 * the hand by Luminel's lightmap for it, the game's own with the lights reaching the eye added to each texel
 * ({@code luminel:hand_light.glsl}), as it lights the hand by the light where the player stands. The loaders' mixins
 * say when the hand is drawn and hand over the lightmap the game asks for; should they not apply, the hand keeps the
 * game's light alone.
 */
public final class HandLight {
    /** The hand's lightmap this frame, or null while the hand keeps the game's. */
    private static GpuTextureView lightmap;
    /** Whether the game is drawing the hand. */
    private static boolean drawing;
    /** How often the hand's lightmap has been given out in place of the game's since last asked. */
    private static int swapped;

    private HandLight() {
    }

    /** Has the frame's hand drawn by that lightmap, or by the game's own for null. */
    static void light(GpuTextureView hand) {
        lightmap = hand;
        drawing = false;
    }

    /** Notes that the game starts or has ended drawing the hand and what it holds. */
    public static void drawing(boolean hand) {
        drawing = hand;
    }

    /** The lightmap the game draws by now: the hand's while the hand is drawn and lit, else the game's own. */
    public static GpuTextureView lightmap(GpuTextureView game) {
        if (!drawing || lightmap == null) {
            return game;
        }
        swapped++;
        return lightmap;
    }

    /** How often the hand's lightmap has been given out in place of the game's since last asked. */
    static int takeSwapped() {
        int taken = swapped;
        swapped = 0;
        return taken;
    }
}
