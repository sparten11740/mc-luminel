package dev.luminel.render;

import com.mojang.blaze3d.systems.RenderSystem;

/**
 * The lights on the first-person hand and what it holds on 1.21.1: once a frame's lights are drawn, the game draws
 * the hand by Luminel's lightmap for it, the game's own with the lights reaching the eye added to each texel
 * ({@code luminel:hand_light.glsl}), as it lights the hand by the light where the player stands. The loaders' mixins
 * say when the hand is drawn and when the game turns its lightmap on; should they not apply, the hand keeps the
 * game's light alone.
 */
public final class HandLight {
    /** Which of the textures the game hands its shaders is the lightmap: the third, its shaders' Sampler2. */
    static final int LIGHTMAP_SHADER_TEXTURE = 2;

    /** The GL texture of the hand's lightmap this frame, or 0 while the hand keeps the game's. */
    private static int lightmap;
    /** Whether the game is drawing the hand. */
    private static boolean drawing;
    /** How often the hand's lightmap has been turned on in place of the game's since last asked. */
    private static int swapped;

    private HandLight() {
    }

    /** Has the frame's hand drawn by that lightmap, a GL texture, or by the game's own for 0. */
    static void light(int hand) {
        lightmap = hand;
        drawing = false;
    }

    /** Notes that the game starts or has ended drawing the hand and what it holds. */
    public static void drawing(boolean hand) {
        drawing = hand;
    }

    /** Just after the game turned its lightmap on for its shaders: the hand's in its place while the hand is drawn. */
    public static void turnedOn() {
        if (drawing && lightmap != 0) {
            RenderSystem.setShaderTexture(LIGHTMAP_SHADER_TEXTURE, lightmap);
            swapped++;
        }
    }

    /** How often the hand's lightmap has been turned on in place of the game's since last asked. */
    static int takeSwapped() {
        int taken = swapped;
        swapped = 0;
        return taken;
    }
}
