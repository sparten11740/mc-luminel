package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.luminel.Luminel;
import dev.luminel.backend.ClearOfBlocks;
import dev.luminel.backend.StretchPoints;
import dev.luminel.lights.DrawnLight;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.dynamicbuffer.DynamicBufferType;
import foundry.veil.api.client.render.framebuffer.FramebufferAttachmentDefinition;
import foundry.veil.api.client.render.framebuffer.FramebufferDefinition;
import foundry.veil.api.client.render.framebuffer.FramebufferManager;
import foundry.veil.api.client.render.framebuffer.VeilFramebuffers;
import foundry.veil.api.client.render.light.data.AreaLightData;
import foundry.veil.api.client.render.light.data.LightData;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.data.SpotLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import foundry.veil.api.client.render.light.renderer.LightRenderer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * The calls into Veil, made only once {@link VeilBackend} finds it usable; Veil's classes are touched nowhere else.
 * Each frame's lights become Veil's, those kept from the last frame changed rather than made again: a light facing
 * every way as point lights ({@link StretchPoints}), a light facing one way as an area light of no width, as Veil's
 * point lights know no facing, and a spot light as Veil's own from 4.4 ({@link Spots}), before that as an area light
 * no wider than a point. A segment whose color runs gives each point the color there, and its area light the
 * middle's, as one of Veil's lights has one color.
 *
 * <p>Veil's occlusion counts the block the light lies in, where ours never does, so a point inside a solid block is
 * drawn without it and an area light lies only as far behind its strip as {@link ClearOfBlocks} finds clear. Veil's
 * buffers are held on from the first frame drawn until another backend takes over: Veil would switch them as its
 * lights come and go, and each switch recompiles the game's shaders.
 */
final class VeilLights {
    /** The name Luminel holds Veil's buffers on under. */
    private static final ResourceLocation BUFFERS = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, "lights");
    /**
     * How far from straight out an area light shines, in radians: all the way round, Veil fading it by that angle, so a
     * strip lying on a floor lights the floor round it at half strength.
     */
    private static final float FACING_ANGLE = (float) Math.PI;
    /**
     * How far behind a facing light its area light lies at most, in blocks, as {@code LUMINEL_FACING_LIFT} in our
     * shader: the surface a strip lies on then lies before the light, where Veil would leave a dark seam along it.
     */
    private static final double AREA_BEHIND = 0.5;
    /** The share of the way along a stretch its middle lies at. */
    private static final double MIDDLE = 0.5;
    /**
     * The nearest behind a facing light its area light may lie, in blocks: a thirty-second before it, for a strip lying
     * on a block's face itself, whose plane is the block's edge.
     */
    private static final double AREA_NEAREST = -1.0 / 32;
    /**
     * The most, as a share of its reach, a facing light's area light reaches farther and shines brighter for lying
     * behind it, so it falls off from the strip itself; more, a short strip would light its sides many times over.
     */
    private static final double MOST_BEHIND_OF_REACH = 0.4;
    /** How long a stretch has to be across its facing to have a way along, in blocks; shorter, it is a point. */
    private static final float SHORTEST_STRETCH = 1e-4F;
    /** How nearly straight up a facing may be for "up" still to give an area light a way along it, as a cosine. */
    private static final float NEARLY_UP = 0.9F;
    /** The least a spot light fades over inside its outer cone, in radians: Veil divides by it. */
    private static final float LEAST_FADE = 1e-3F;
    /**
     * How far from a light, as a share of its reach, Veil's light is as bright as ours: half way. Veil's falls off as
     * the cube of what is left of its reach, so nearer it reads a little dimmer (0.87 of ours a quarter of the way),
     * and brighter than ours for a light with a gentler falloff.
     */
    private static final double MATCHED_AT = 0.5;
    /**
     * How much brighter a light is handed to Veil than its intensity for it to read as ours at {@link #MATCHED_AT},
     * at a falloff of 1.
     */
    private static final double MATCHED = falloff(MATCHED_AT) / veilFalloff(MATCHED_AT);
    /**
     * How much brighter again, for white concrete to read as under ours: Veil adds light times the surface's own
     * color, ours screens it in.
     */
    private static final double GAIN = 1.1;
    /**
     * The light Veil gives a surface turned away from a point light, as a share of what one facing it takes
     * ({@code MINECRAFT_AMBIENT_LIGHT} in Veil's shaders): Veil lights it by the cosine plus this, over one plus this.
     */
    private static final double VEIL_AMBIENT = 0.4;

    private final LightRenderer renderer = VeilRenderSystem.renderer().getLightRenderer();
    private final List<LightRenderHandle<PointLightData>> points = new ArrayList<>();
    private final List<LightRenderHandle<AreaLightData>> areas = new ArrayList<>();
    /** Where the point being placed goes, x, y and z; reused every frame. */
    private final double[] at = new double[3];
    /** Scratch for a light's color at a point of its stretch, red, green and blue from 0 to 1. */
    private final float[] color = new float[3];
    /** An area light's own axes in the world, and its turn from them; reused every frame. */
    private final Vector3f along = new Vector3f();
    private final Vector3f across = new Vector3f();
    private final Vector3f out = new Vector3f();
    private final Matrix3f turn = new Matrix3f();
    /** The block asked whether it stops light; reused every frame. */
    private final BlockPos.MutableBlockPos block = new BlockPos.MutableBlockPos();
    /** The level's blocks, as {@link ClearOfBlocks} asks whether they stop light. */
    private final ClearOfBlocks.Blocks blocks = this::stopsLight;
    /** Veil's own spot lights, or null before Veil 4.4. */
    private final Spots spots;
    /** Whether Luminel holds Veil's buffers on. */
    private boolean buffersHeld;
    /** The main depth texture last asked for its format, and that format as Veil names it, null if Veil has none. */
    private int checkedDepth = -1;
    private FramebufferAttachmentDefinition.Format mainDepth;

    /** The calls into Veil, spot lights drawn as Veil's own where it has them ({@code spotLights}). */
    VeilLights(boolean spotLights) {
        spots = spotLights ? new Spots() : null;
    }

    /** Has Veil draw this frame's lights against the depth of {@code main}, the main render target. */
    void draw(RenderTarget main, List<? extends DrawnLight> lights, boolean shadows) {
        if (!lights.isEmpty() && !buffersHeld) {
            VeilRenderSystem.renderer().enableBuffers(BUFFERS, DynamicBufferType.ALBEDO, DynamicBufferType.NORMAL);
            buffersHeld = true;
        }
        matchLightDepth(main);
        int point = 0;
        int area = 0;
        int spot = 0;
        for (DrawnLight light : lights) {
            boolean occluded = shadows && light.shadows();
            if (light.hasCone() && spots != null) {
                spots.shine(spot++, light, occluded);
            } else if (light.hasCone()) {
                shineSpot(kept(areas, area++, AreaLightData::new), light, occluded);
            } else if (light.hasFacing()) {
                shineArea(kept(areas, area++, AreaLightData::new), light, occluded);
            } else {
                point = shinePoints(light, point, occluded);
            }
        }
        trim(points, point);
        trim(areas, area);
        if (spots != null) {
            trim(spots.lights, spot);
        }
    }

    /** How many of Veil's lights stand for Luminel's, for the status command. */
    String report() {
        String spotLights = spots == null ? "" : ", " + spots.lights.size() + " spot lights";
        return points.size() + " point lights, " + areas.size() + " area lights" + spotLights + " in Veil's renderer";
    }

    /** Takes every light out of Veil's renderer and lets Veil's buffers go. */
    void release() {
        dropLights();
        if (buffersHeld) {
            VeilRenderSystem.renderer().disableBuffers(BUFFERS);
            buffersHeld = false;
        }
    }

    /** Takes every light out of Veil's renderer as the player leaves a level, when Veil frees its light renderer. */
    void dropLights() {
        trim(points, 0);
        trim(areas, 0);
        if (spots != null) {
            trim(spots.lights, 0);
        }
    }

    /** Places the points standing for a light facing every way from the {@code first} kept; answers where they end. */
    private int shinePoints(DrawnLight light, int first, boolean occluded) {
        int count = StretchPoints.count(light);
        float brightness = brightness(light) / overlap(light, count);
        for (int index = 0; index < count; index++) {
            StretchPoints.place(light, index, count, at);
            PointLightData point = kept(points, first + index, PointLightData::new);
            point.setPosition(at[0], at[1], at[2]).setRadius(light.reach())
                .setOcclusionEnabled(occluded && !stopsLight(at[0], at[1], at[2]));
            light.colorAlong(StretchPoints.share(index, count), color);
            shine(point, color, brightness);
        }
        return first + count;
    }

    /**
     * How many times over a stretch's points light a surface facing its middle {@link #MATCHED_AT} of its reach away,
     * against one point: their reaches overlap, where ours lights a stretch by its nearest point alone.
     */
    private static float overlap(DrawnLight light, int count) {
        if (count == 1) {
            return 1;
        }
        double spacing = Math.sqrt(square(light.x2() - light.x1()) + square(light.y2() - light.y1())
            + square(light.z2() - light.z1())) / (count - 1) / light.reach();
        double sum = 0;
        for (int index = 0; index < count; index++) {
            double distance = Math.hypot(MATCHED_AT, (index - (count - 1) / 2.0) * spacing);
            sum += veilFalloff(distance) * (MATCHED_AT / distance + VEIL_AMBIENT) / (1 + VEIL_AMBIENT);
        }
        return (float) (sum / veilFalloff(MATCHED_AT));
    }

    /**
     * Places an area light for a light facing one way, as far behind it as {@link ClearOfBlocks} finds clear; a strip
     * set into a block lies {@link #AREA_BEHIND} behind, without occlusion.
     */
    private void shineArea(AreaLightData area, DrawnLight light, boolean occluded) {
        double behind = ClearOfBlocks.behind(light, AREA_BEHIND, AREA_NEAREST, blocks);
        boolean clear = !Double.isNaN(behind);
        if (!clear) {
            behind = AREA_BEHIND;
        }
        double most = MOST_BEHIND_OF_REACH * light.reach();
        double radius = light.reach() + Math.clamp(behind, -most, most);
        float length = orient(area.getOrientationMutable(), light);
        area.setSize(length / 2, 0).setAngle(FACING_ANGLE).setDistance((float) radius)
            .setOcclusionEnabled(occluded && clear);
        light.colorAlong(MIDDLE, color);
        shine(area, color, (float) (brightness(light) * Math.pow(radius / light.reach(), 3)));
        // Last: on Veil 4.3 only setting the position marks the light changed, its orientation included.
        area.getPositionMutable().set((light.x1() + light.x2()) / 2 - light.facingX() * behind,
            (light.y1() + light.y2()) / 2 - light.facingY() * behind,
            (light.z1() + light.z2()) / 2 - light.facingZ() * behind);
    }

    /** Places an area light no wider than a point for a spot light before Veil 4.4, its angle the outer cone. */
    private void shineSpot(AreaLightData area, DrawnLight light, boolean occluded) {
        orient(area.getOrientationMutable(), light);
        area.setSize(0, 0).setAngle(light.coneOuter()).setDistance(light.reach())
            .setOcclusionEnabled(occluded && notInSolidBlock(light));
        shine(area, light, brightness(light));
        // Last, as in shineArea.
        area.getPositionMutable().set(light.x1(), light.y1(), light.z1());
    }

    /**
     * Turns one of Veil's lights to a light's facing: its x along the stretch (any way across the facing for a point),
     * its z the way it shines. Answers the stretch's length across the facing, in blocks.
     */
    private float orient(Quaternionf orientation, DrawnLight light) {
        out.set((float) light.facingX(), (float) light.facingY(), (float) light.facingZ());
        along.set((float) (light.x2() - light.x1()), (float) (light.y2() - light.y1()),
            (float) (light.z2() - light.z1()));
        float length = along.fma(-along.dot(out), out).length();
        if (length < SHORTEST_STRETCH) {
            along.set(0, 1, 0);
            if (Math.abs(out.y) > NEARLY_UP) {
                along.set(1, 0, 0);
            }
            along.orthogonalizeUnit(out);
        } else {
            along.div(length);
        }
        out.cross(along, across);
        orientation.setFromNormalized(turn.set(along, across, out)).conjugate();
        return length;
    }

    /** Whether a spot light lies in no solid block, so Veil's occlusion may stop it. */
    private boolean notInSolidBlock(DrawnLight light) {
        return !stopsLight(light.x1(), light.y1(), light.z1());
    }

    /** Whether the block at a place in the world stops light, as Veil's grid counts it. */
    private boolean stopsLight(double x, double y, double z) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && Occluders.fullCube(level.getBlockState(block.set(x, y, z)));
    }

    /** Gives one of Veil's lights the light's color, and that brightness. */
    private static void shine(LightData data, DrawnLight light, float brightness) {
        data.setColor(light.red(), light.green(), light.blue());
        data.setBrightness(brightness);
    }

    /** Gives one of Veil's lights a color, red, green and blue from 0 to 1, and that brightness. */
    private static void shine(LightData data, float[] rgb, float brightness) {
        data.setColor(rgb[0], rgb[1], rgb[2]);
        data.setBrightness(brightness);
    }

    /**
     * How bright a light is handed to Veil: its intensity and fade, times {@link #MATCHED}, how much more a gentler
     * falloff leaves there, {@link #GAIN} and the brightness our renderer draws lights at
     * ({@link LightBlocks#BRIGHTNESS}).
     */
    private static float brightness(DrawnLight light) {
        return (float) (light.intensity() * light.fade() * MATCHED
            * Math.pow(LightBlocks.DIMMER_HALFWAY, 1 - light.falloff()) * GAIN * LightBlocks.BRIGHTNESS);
    }

    /** Our renderer's falloff ({@code luminelFalloff}) at the most, 1, at a distance as a share of the reach. */
    private static double falloff(double distance) {
        double share = square(distance);
        return share < 1 ? square(1 - share) / (1 + LightBlocks.DISTANCE_FALLOFF * share) : 0;
    }

    /** Veil's falloff ({@code attenuate_no_cusp}), at a distance as a share of the radius. */
    private static double veilFalloff(double distance) {
        return distance < 1 ? Math.pow(1 - distance, 3) : 0;
    }

    private static double square(double value) {
        return value * value;
    }

    /** The {@code index}th light kept, added to Veil's renderer when missing or freed by Veil. */
    private <T extends LightData> T kept(List<LightRenderHandle<T>> kept, int index, Supplier<T> make) {
        if (index == kept.size()) {
            kept.add(renderer.addLight(make.get()));
        } else if (!kept.get(index).isValid()) {
            kept.set(index, renderer.addLight(make.get()));
        }
        return kept.get(index).getLightData();
    }

    /** Frees the lights kept beyond the first {@code count}, taking them out of Veil's renderer. */
    private static void trim(List<? extends LightRenderHandle<?>> kept, int count) {
        while (kept.size() > count) {
            kept.remove(kept.size() - 1).free();
        }
    }

    /**
     * Gives Veil's light framebuffer the main depth's format, again after each resource reload resets it. Veil copies
     * the main depth before drawing, and a copy between formats fails, leaving the lights without depth: Veil asks for
     * depth of no set size, and NeoForge gives the main depth a stencil once any mod asks for one.
     */
    private void matchLightDepth(RenderTarget main) {
        if (main.getDepthTextureId() != checkedDepth) {
            checkedDepth = main.getDepthTextureId();
            mainDepth = depthFormat(checkedDepth);
        }
        if (mainDepth == null) {
            return;
        }
        FramebufferManager framebuffers = VeilRenderSystem.renderer().getFramebufferManager();
        FramebufferDefinition light = framebuffers.getFramebufferDefinition(VeilFramebuffers.LIGHT);
        FramebufferAttachmentDefinition depth = light == null ? null : light.depthBuffer();
        if (depth == null || depth.format() == mainDepth) {
            return;
        }
        FramebufferAttachmentDefinition matched = new FramebufferAttachmentDefinition(depth.type(), mainDepth, true,
            depth.filter(), depth.levels(), depth.name());
        framebuffers.setDefinition(VeilFramebuffers.LIGHT, new FramebufferDefinition(light.width(), light.height(),
            light.colorBuffers(), matched, light.autoClear()));
        Luminel.LOGGER.info("Veil's light framebuffer takes the main depth's format, {}, in place of {}", mainDepth,
            depth.format());
    }

    /** Veil's name for the format a depth texture is stored in, or null when Veil has none for it. */
    private static FramebufferAttachmentDefinition.Format depthFormat(int texture) {
        GlStateManager._bindTexture(texture);
        int stored = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
        GlStateManager._bindTexture(0);
        for (FramebufferAttachmentDefinition.Format format : FramebufferAttachmentDefinition.Format.values()) {
            if (format.getInternalFormat() == stored) {
                return format;
            }
        }
        return null;
    }

    /**
     * Veil's own spot lights, from 4.4: Veil's size is the outer cone, its angle the band faded over to the inner. A
     * class of its own, so Veil 4.3, lacking them, never loads it.
     */
    private final class Spots {
        private final List<LightRenderHandle<SpotLightData>> lights = new ArrayList<>();

        /** Places the {@code index}th spot light kept for a light, solid blocks stopping it when {@code occluded}. */
        void shine(int index, DrawnLight light, boolean occluded) {
            SpotLightData spot = kept(lights, index, SpotLightData::new);
            orient(spot.getOrientationMutable(), light);
            spot.setSize(light.coneOuter()).setAngle(Math.max(light.coneOuter() - light.coneInner(), LEAST_FADE))
                .setDistance(light.reach()).setOcclusionEnabled(occluded && notInSolidBlock(light));
            VeilLights.shine(spot, light, brightness(light));
            spot.getPositionMutable().set(light.x1(), light.y1(), light.z1());
        }
    }
}
