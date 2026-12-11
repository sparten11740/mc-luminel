package dev.luminel.examples;

import dev.luminel.api.LitQuads;
import dev.luminel.api.TexturedQuads;

/** A sign's glow: a texture over its face. */
final class SignGlow {
    /** A texture in the mod's resource pack. */
    private static final String GLOW = "mymod:textures/misc/sign_glow.png";

    /** The glow over the north face of the block at x, y, z, tinted by argb. */
    static void draw(LitQuads quads, int x, int y, int z, int argb) {
        if (!quads.room(1)) {
            return;
        }
        TexturedQuads glow = quads.textured(GLOW);
        glow.corner(x + 1, y + 1, z, 0F, 0F, argb);
        glow.corner(x, y + 1, z, 1F, 0F, argb);
        glow.corner(x, y, z, 1F, 1F, argb);
        glow.corner(x + 1, y, z, 0F, 1F, argb);
    }
}
