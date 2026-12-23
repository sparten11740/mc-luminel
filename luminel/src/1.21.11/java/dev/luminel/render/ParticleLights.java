package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;

/**
 * The lights on the game's particles from 1.21.11: once lights are drawn, the game draws its particles by Luminel's
 * particle pipelines ({@link LightPipelines#particles}) in place of its own, each given the blocks and textures the
 * lights were drawn with; opaque particles drawn before the lights' pass, as from 26.1 or under Iris without a pack,
 * those of the frame before. Layers sampling the block or the item atlas are pieces of blocks and items, mods' own
 * particles there among them, which show strong light as a wall does.
 * The loaders' mixins hand over the render pass each layer of particles is drawn in and the pipeline it is drawn by;
 * should they not apply, particles keep the game's light alone.
 */
public final class ParticleLights {
    /**
     * What gives a render pass what the particle pipeline drawing in it names, while the frame's particles are lit; or
     * null.
     */
    private static BiConsumer<RenderPass, RenderPipeline> binding;
    /** The render pass the game is drawing particles in. */
    private static RenderPass drawing;
    /** Whether the layer being drawn is of pieces of blocks and items, by the atlas its sprites lie in. */
    private static boolean pieces;
    /** How many layers of particles have been drawn by Luminel's pipelines since last asked. */
    private static int swapped;
    /** Whether the frame's lights are still to be drawn, so the blocks bound are the frame before's. */
    private static boolean beforeLights;
    /** Whether a layer of particles has been drawn marked as lit already since last asked. */
    private static boolean marked;

    private ParticleLights() {
    }

    /** Has the frame's particles lit from now on by what {@code bind} gives their render pass, or unlit for null. */
    static void light(BiConsumer<RenderPass, RenderPipeline> bind) {
        binding = bind;
        drawing = null;
        beforeLights = false;
    }

    /** Notes that a frame is begun whose lights are still to be drawn, the frame before's lighting its particles. */
    static void beforeLights() {
        beforeLights = true;
    }

    /** Notes the render pass the game draws a group of particles in. */
    public static void drawingIn(RenderPass pass) {
        drawing = pass;
        pieces = false;
    }

    /** Notes the atlas the sprites of the layer drawn next lie in. */
    public static void drawingFrom(Identifier atlas) {
        pieces = atlas.equals(TextureAtlas.LOCATION_BLOCKS) || atlas.equals(TextureAtlas.LOCATION_ITEMS);
    }

    /**
     * The pipeline a layer of particles is drawn by: Luminel's in place of the game's while the frame's particles are
     * lit, the render pass they are drawn in given what it reads.
     */
    public static RenderPipeline pipeline(RenderPipeline game) {
        RenderPipeline ours = binding == null || drawing == null ? null
            : LightPipelines.particles(game, beforeLights, pieces);
        //? if >=26.3 {
        /*if (pieces && ours != null && !LoadedPipelines.has(ours)) {
            ours = LightPipelines.particles(game, beforeLights, false);
        }
        *///?}
        if (ours == null
            //? if >=26.3
            /*|| !LoadedPipelines.has(ours)*/
        ) {
            return game;
        }
        binding.accept(drawing, ours);
        swapped++;
        marked |= LightPipelines.marks(ours);
        return ours;
    }

    /** How many layers of particles Luminel's pipelines have drawn since last asked. */
    static int takeSwapped() {
        int taken = swapped;
        swapped = 0;
        return taken;
    }

    /** Whether a layer of particles has been drawn marked as lit already, before the lights' pass, since last asked. */
    static boolean takeMarked() {
        boolean taken = marked;
        marked = false;
        return taken;
    }
}
