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
 * The calls into Veil and the lights Luminel keeps in its light renderer, made only once Veil is known to be there and
 * usable ({@link VeilBackend}); Veil's classes are touched nowhere else. Each frame's lights become Veil's, the lights
 * kept from the last frame changed rather than made again, and added or freed only as their number changes:
 * <ul>
 * <li>a light facing every way becomes Veil's point lights, its reach their radius, a segment light points at most
 * half its reach apart ({@link StretchPoints}), dimmed by their overlap;</li>
 * <li>a light facing one way becomes one of Veil's area lights, as long as its stretch and of no width, shining out of
 * its facing from a little behind it: Veil's point lights know no facing. Veil fades an area light by the angle from
 * straight out, to nothing straight behind it, rather than stopping it at its own plane, so what lies behind a strip's
 * wall at a slant still catches a little of it;</li>
 * <li>a spot light becomes one of Veil's spot lights where Veil has them, from 4.4 ({@link Spots}); before, one of
 * its area lights no wider than a point, turned to its aim, its angle the outer cone, which keeps full strength only
 * straight along the aim, as it has no inner cone.</li>
 * </ul>
 * Each takes the light's colour, its intensity times its fade grown to read as bright as ours half way to its reach
 * ({@link #brightness}), and Veil's occlusion where solid blocks are to stop it (shadows on and its group asking for
 * them). Veil's occlusion marches each pixel's ray through Veil's own grid of the blocks round the camera to the light,
 * and counts the block the light lies in, unlike our renderer, whose light's own block never hides it: a light Veil
 * would draw from inside a solid block would light nothing at all. So a point inside a solid block, as in a lamp, is
 * drawn without occlusion, passing walls as before; and an area light lies only as far behind its strip as stays out
 * of solid blocks ({@link ClearOfBlocks}), just short of the wall a strip lies on, so a strip on a wall keeps its
 * shadows, and lights its room alike with or without them.
 * Veil draws them from two buffers it adds to the world's drawing (each pixel's own colour and the way its surface
 * faces), which Luminel holds on from the first frame drawn until another backend takes over: Veil turns them on and
 * off itself as its lights come and go, and each switch recompiles the game's shaders, a hitch each time.
 */
final class VeilLights {
    /** The name Luminel holds Veil's buffers on under. */
    private static final ResourceLocation BUFFERS = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, "lights");
    /**
     * How far from straight out of its facing an area light shines, in radians: all the way round to straight behind,
     * where Veil has faded it out; along the surface a strip lies on, half way round, it lights at half strength, so a
     * strip lying on a floor lights the floor round it.
     */
    private static final float FACING_ANGLE = (float) Math.PI;
    /**
     * How far behind a facing light its area light lies at most, in blocks, as far as our renderer's shader lifts a
     * facing light for the surface it lies on ({@code LUMINEL_FACING_LIFT}): a strip held off a floor or a wall has
     * that surface straight below its own plane, where Veil's fade by the angle from straight out leaves nothing, a
     * dark seam along the strip; moved back, the surface lies before the light. A strip lying on a solid block moves
     * back only to just short of it ({@link ClearOfBlocks}), so its seam narrows to a hairline, where the strip's own
     * model lies.
     */
    private static final double AREA_BEHIND = 0.5;
    /**
     * The nearest behind a facing light its area light may lie, in blocks, where a solid block stands within {@link
     * #AREA_BEHIND} behind it: a thirty-second of a block before the light, for a strip lying on a block's face itself,
     * whose plane lies on the block's edge. Drawn so near the surface it lies on, an area light lights that surface at
     * half strength, as {@link #FACING_ANGLE} says.
     */
    private static final double AREA_NEAREST = -1.0 / 32;
    /**
     * How far, as a share of its reach, a facing light's area light reaches farther and shines brighter for lying
     * behind it, so that straight out of its facing it falls off from the light itself; farther, a short strip's area
     * light would shine many times over on what lies beside it.
     */
    private static final double MOST_BEHIND_OF_REACH = 0.4;
    /** How long a stretch has to be across its facing to have a way along, in blocks; shorter, it is a point. */
    private static final float SHORTEST_STRETCH = 1e-4F;
    /** How nearly straight up a facing may be for "up" still to give an area light a way along it, as a cosine. */
    private static final float NEARLY_UP = 0.9F;
    /** The least a spot light fades over inside its outer cone, in radians: Veil divides by it. */
    private static final float LEAST_FADE = 1e-3F;
    /**
     * How far from a light, as a share of its reach, Veil's light is as bright as ours: half way, as the checks' lights
     * hang over the pad. Veil's falls off as the cube of what is left of its reach, far faster than ours, so nearer it
     * reads brighter (3.6 times at the light) and farther dimmer (half three quarters of the way).
     */
    private static final double MATCHED_AT = 0.5;
    /** How much brighter a light is handed to Veil than its intensity for it to read as ours at {@link #MATCHED_AT}. */
    private static final double MATCHED = falloff(MATCHED_AT) / veilFalloff(MATCHED_AT);
    /**
     * How much brighter again a light is handed to Veil, so that it reads on the moonlit white pad as ours does: Veil
     * adds it times the surface's own colour (0.82 for white concrete), ours screens it into the surface.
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
    /** Where the point being placed goes, x, y and z: kept, as lights are placed every frame. */
    private final double[] at = new double[3];
    /** An area light's own axes in the world, and its turn from them: kept, as lights are placed every frame. */
    private final Vector3f along = new Vector3f();
    private final Vector3f across = new Vector3f();
    private final Vector3f out = new Vector3f();
    private final Matrix3f turn = new Matrix3f();
    /** The block asked whether it stops light: kept, as lights are placed every frame. */
    private final BlockPos.MutableBlockPos block = new BlockPos.MutableBlockPos();
    /** The level's blocks, as {@link ClearOfBlocks} asks whether they stop light. */
    private final ClearOfBlocks.Blocks blocks = this::stopsLight;
    /** Veil's own spot lights, or null before Veil 4.4, which lacks them. */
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

    /**
     * Has Veil draw this frame's lights, {@code main} the main render target, whose depth Veil copies, solid blocks
     * stopping those that ask for it when {@code shadows}.
     */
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

    /**
     * Takes every light out of Veil's renderer, as the player leaves a level: leaving a world, Veil frees its light
     * renderer and every handle with it.
     */
    void dropLights() {
        trim(points, 0);
        trim(areas, 0);
        if (spots != null) {
            trim(spots.lights, 0);
        }
    }

    /**
     * Places the points standing for a light facing every way, from the {@code first} kept, each dimmed by how much
     * they overlap, solid blocks stopping them when {@code occluded}; answers where they end.
     */
    private int shinePoints(DrawnLight light, int first, boolean occluded) {
        int count = StretchPoints.count(light);
        float brightness = brightness(light) / overlap(light, count);
        for (int index = 0; index < count; index++) {
            StretchPoints.place(light, index, count, at);
            PointLightData point = kept(points, first + index, PointLightData::new);
            point.setPosition(at[0], at[1], at[2]).setRadius(light.reach())
                .setOcclusionEnabled(occluded && !stopsLight(at[0], at[1], at[2]));
            shine(point, light, brightness);
        }
        return first + count;
    }

    /**
     * How many times over the points standing for a stretch light light a surface facing the stretch's middle {@link
     * #MATCHED_AT} of its reach away, against one point there: their reaches overlap, where our renderer lights a
     * stretch by its nearest point alone.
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
     * Places an area light for a light facing one way: its middle half way along the stretch and as far behind it as
     * {@link ClearOfBlocks} finds clear, up to {@link #AREA_BEHIND}, and reaching that much farther ({@link
     * #MOST_BEHIND_OF_REACH}), turned to the light ({@link #orient}), solid blocks stopping it when {@code occluded},
     * unless the strip is set into a block, when it lies {@link #AREA_BEHIND} behind without occlusion.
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
        shine(area, light, (float) (brightness(light) * Math.pow(radius / light.reach(), 3)));
        // Last, as only the position marks the light changed for Veil 4.3, its orientation with it.
        area.getPositionMutable().set((light.x1() + light.x2()) / 2 - light.facingX() * behind,
            (light.y1() + light.y2()) / 2 - light.facingY() * behind,
            (light.z1() + light.z2()) / 2 - light.facingZ() * behind);
    }

    /**
     * Places an area light for a spot light, where Veil has no spot lights: no wider than a point, at the spot's place,
     * turned to its aim ({@link #orient}), its angle the spot's outer cone, solid blocks stopping it when {@code
     * occluded} unless it lies inside a solid block, whose block Veil's march would count.
     */
    private void shineSpot(AreaLightData area, DrawnLight light, boolean occluded) {
        orient(area.getOrientationMutable(), light);
        area.setSize(0, 0).setAngle(light.coneOuter()).setDistance(light.reach())
            .setOcclusionEnabled(occluded && notInSolidBlock(light));
        shine(area, light, brightness(light));
        // Last, as only the position marks the light changed for Veil 4.3, its orientation with it.
        area.getPositionMutable().set(light.x1(), light.y1(), light.z1());
    }

    /**
     * Turns one of Veil's lights to a light's facing, its length along the light's stretch, or any way across the
     * facing for a point; the stretch's length across the facing, in blocks. Veil turns a point in the world into the
     * light's own frame with its orientation: its length along x, across it y, the way it shines z.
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

    /** Whether a spot light lies in no solid block, which Veil's march would count, so that occlusion may stop it. */
    private boolean notInSolidBlock(DrawnLight light) {
        return !stopsLight(light.x1(), light.y1(), light.z1());
    }

    /** Whether the block at a place in the world stops light, as Veil's grid counts it, so Veil's march ends there. */
    private boolean stopsLight(double x, double y, double z) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && Occluders.stopsLight(level.getBlockState(block.set(x, y, z)));
    }

    /** Gives one of Veil's lights the light's colour, and that brightness. */
    private static void shine(LightData data, DrawnLight light, float brightness) {
        data.setColor(light.red(), light.green(), light.blue());
        data.setBrightness(brightness);
    }

    /** How bright a light is handed to Veil: its intensity and fade, times {@link #MATCHED} and {@link #GAIN}. */
    private static float brightness(DrawnLight light) {
        return (float) (light.intensity() * light.fade() * MATCHED * GAIN);
    }

    /** Our renderer's falloff ({@code luminelFalloff}), at a distance as a share of the reach. */
    private static double falloff(double distance) {
        double share = square(distance);
        return share < 1 ? square(1 - share) / (1 + share) : 0;
    }

    /** Veil's falloff ({@code attenuate_no_cusp}), at a distance as a share of the radius. */
    private static double veilFalloff(double distance) {
        return distance < 1 ? Math.pow(1 - distance, 3) : 0;
    }

    private static double square(double value) {
        return value * value;
    }

    /**
     * The light data of the {@code index}th light kept, adding one to Veil's renderer when there are not so many, or in
     * place of one whose renderer Veil has freed.
     */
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
     * Gives Veil's light framebuffer the very depth format the main target's depth is stored in, unless it has it
     * already (again after each resource reload, which sets it back). Veil copies the main depth across before it
     * draws its lights, and a copy of depth between two formats fails: Veil asks for depth of no set size, which a
     * driver may store otherwise than the main depth (the game asks for floating-point depth), and once any mod asks
     * for a stencil, NeoForge gives the main depth one, a format of its own. Each failed copy is a GL error, and the
     * lights are drawn against no depth at all.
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
     * Veil's own spot lights, from 4.4: at a spot light's place, turned to its aim, Veil's size its outer cone and
     * Veil's angle the band it fades over to the inner. A class of its own, which Veil 4.3, lacking them, never loads.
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
