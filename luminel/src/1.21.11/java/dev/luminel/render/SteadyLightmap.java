package dev.luminel.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.renderer.MappableRingBuffer;
//? if <26.2 {
import com.mojang.blaze3d.textures.TextureFormat;
//?} else {
/*import com.mojang.blaze3d.GpuFormat;
import net.minecraft.util.ARGB;
*///?}

/**
 * The game's lightmap without its block light's flicker, which the light shader judges the game's light by, so a
 * judgement holds still while that light flickers ({@code luminel:game_light.glsl}): the game draws it by its own code
 * as it draws its lightmap, the flicker held at 0, into a texture of Luminel's from a uniform ring of its own, so the
 * game's ring turns once a draw as before. The loaders' mixins have it drawn; until it is, or should they not apply,
 * the game's own lightmap serves.
 */
public final class SteadyLightmap {
    /** Drawn into and read; from 26.1 the command encoder clears only a texture it may copy into. */
    private static final int USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING
        | GpuTexture.USAGE_COPY_DST;
    /** The uniform ring's usage, as the game's: a uniform buffer written by mapping it. */
    private static final int RING_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE;

    private static final DrawnByGame<GpuTextureView> DRAWN = new DrawnByGame<>("steady lightmap",
        SteadyLightmap::made);
    private static MappableRingBuffer ring;
    //? if >=26.1 {
    /*/^* The block light's flicker the game's lightmap is drawn with now, where its inputs come apart from drawing. ^/
    private static float flicker;
    *///?}

    private SteadyLightmap() {
    }

    /** The view the game is to draw it into now; null while the game draws it. */
    public static GpuTextureView drawInto() {
        return DRAWN.drawInto();
    }

    /** Notes that the game's draw into it is over, and whether it ran its course. */
    public static void drawnInto(boolean ran) {
        DRAWN.drawnInto(ran);
    }

    /** The uniform ring the game draws it from, made as first asked for as large as the game's. */
    public static MappableRingBuffer ring(MappableRingBuffer game) {
        if (ring == null) {
            ring = new MappableRingBuffer(() -> "Luminel steady lightmap UBO", RING_USAGE, game.size());
        }
        return ring;
    }
    //? if >=26.1 {
    /*

    /^* Notes the block light's flicker the game's lightmap is drawn with. ^/
    public static void flicker(float now) {
        flicker = now;
    }

    /^* The block light's factor the game draws its lightmap by with the flicker held at 0, from the factor with it. ^/
    public static float steadyFactor(float flickering) {
        return flickering - flicker;
    }
    *///?}

    /** The steady lightmap once drawn, else the game's. */
    static GpuTextureView lightmap(GpuTextureView game) {
        return DRAWN.orGame(game);
    }

    /** The texture, cleared to white as the game's is, and the view the shader reads it by. */
    private static GpuTextureView made() {
        GpuDevice device = RenderSystem.getDevice();
        //? if <26.2 {
        GpuTexture texture = device.createTexture(() -> "Luminel steady lightmap", USAGE, TextureFormat.RGBA8,
            GameLight.LEVELS, GameLight.LEVELS, 1, 1);
        device.createCommandEncoder().clearColorTexture(texture, -1);
        //?} else {
        /*GpuTexture texture = device.createTexture(() -> "Luminel steady lightmap", USAGE, GpuFormat.RGBA8_UNORM,
            GameLight.LEVELS, GameLight.LEVELS, 1, 1);
        device.createCommandEncoder().clearColorTexture(texture, ARGB.vector4fFromARGB32(-1));
        *///?}
        return device.createTextureView(texture);
    }
}
