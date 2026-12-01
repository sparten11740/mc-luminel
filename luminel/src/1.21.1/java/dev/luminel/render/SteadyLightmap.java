package dev.luminel.render;

import net.minecraft.client.renderer.texture.DynamicTexture;

/**
 * The game's lightmap without its block light's flicker, which the light shader judges the game's light by, so a
 * judgement holds still while that light flickers ({@code luminel:game_light.glsl}): the game works it out by its own
 * code as it works out its lightmap, the flicker held at 0. The loaders' mixins have it worked out; until it is, or
 * should they not apply, the game's own lightmap serves.
 */
public final class SteadyLightmap {
    /** A pixel of white. */
    private static final int WHITE = -1;

    private static final DrawnByGame<DynamicTexture> DRAWN = new DrawnByGame<>("steady lightmap",
        SteadyLightmap::made);

    private SteadyLightmap() {
    }

    /** The texture the game is to work it out into now; null while the game works it out. */
    public static DynamicTexture drawInto() {
        return DRAWN.drawInto();
    }

    /**
     * Notes that the game's working it out is over, and whether it ran its course: its upload leaves the texture read
     * texel by texel, so it is read between its texels again, as the game reads its own.
     */
    public static void drawnInto(DynamicTexture texture, boolean ran) {
        texture.setFilter(true, false);
        DRAWN.drawnInto(ran);
    }

    /** The GL texture of the steady lightmap once worked out, else the game's. */
    static int lightmap(int game) {
        DynamicTexture drawn = DRAWN.orGame(null);
        return drawn == null ? game : drawn.getId();
    }

    /** The texture, white as the game's lightmap starts. */
    private static DynamicTexture made() {
        DynamicTexture texture = new DynamicTexture(GameLight.LEVELS, GameLight.LEVELS, false);
        texture.getPixels().fillRect(0, 0, GameLight.LEVELS, GameLight.LEVELS, WHITE);
        texture.upload();
        return texture;
    }
}
