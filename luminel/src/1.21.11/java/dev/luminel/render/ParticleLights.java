package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import java.util.function.Consumer;

/**
 * The lights on the game's particles from 1.21.11: once lights are drawn, the game draws its particles by Luminel's
 * particle pipelines ({@link LightPipelines#particles}) in place of its own, each given the blocks and textures the
 * lights were drawn with; from 26.1 the opaque particles, drawn before the lights' pass, those of the frame before.
 * The loaders' mixins hand over the render pass each layer of particles is drawn in and the pipeline it is drawn by;
 * should they not apply, particles keep the game's light alone.
 */
public final class ParticleLights {
    /** What gives a render pass what Luminel's particle shader reads, while the frame's particles are lit; or null. */
    private static Consumer<RenderPass> binding;
    /** The render pass the game is drawing particles in. */
    private static RenderPass drawing;
    /** How many layers of particles have been drawn by Luminel's pipelines since last asked. */
    private static int swapped;

    private ParticleLights() {
    }

    /** Has the frame's particles lit from now on by what {@code bind} gives their render pass, or unlit for null. */
    static void light(Consumer<RenderPass> bind) {
        binding = bind;
        drawing = null;
    }

    /** Notes the render pass the game draws a group of particles in. */
    public static void drawingIn(RenderPass pass) {
        drawing = pass;
    }

    /**
     * The pipeline a layer of particles is drawn by: Luminel's in place of the game's while the frame's particles are
     * lit, the render pass they are drawn in given what it reads.
     */
    public static RenderPipeline pipeline(RenderPipeline game) {
        RenderPipeline ours = binding == null || drawing == null ? null : LightPipelines.particles(game);
        if (ours == null) {
            return game;
        }
        binding.accept(drawing);
        swapped++;
        return ours;
    }

    /** How many layers of particles Luminel's pipelines have drawn since last asked. */
    static int takeSwapped() {
        int taken = swapped;
        swapped = 0;
        return taken;
    }
}
