package dev.luminel.backend;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.luminel.Luminel;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.dynamicbuffer.DynamicBufferType;
import foundry.veil.api.client.render.framebuffer.FramebufferAttachmentDefinition;
import foundry.veil.api.client.render.framebuffer.FramebufferDefinition;
import foundry.veil.api.client.render.framebuffer.FramebufferManager;
import foundry.veil.api.client.render.framebuffer.VeilFramebuffers;
import foundry.veil.api.client.render.light.data.AreaLightData;
import foundry.veil.api.client.render.light.data.LightData;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import foundry.veil.api.client.render.light.renderer.LightRenderer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * The calls into Veil and the lights Luminel keeps in its light renderer, made only once Veil is known to be there and
 * usable ({@link VeilBackend}); Veil's classes are touched nowhere else. Each frame's lights become Veil's, the lights
 * kept from the last frame changed rather than made again, and added or freed only as their number changes:
 * <ul>
 * <li>a light facing every way becomes Veil's point lights, its reach their radius, a segment light points at most
 * half its reach apart ({@link StretchPoints});</li>
 * <li>a light facing one way becomes one of Veil's area lights, as long as its stretch and of no width, shining out of
 * its facing from a little behind it: Veil's point lights know no facing. Veil fades an area light by the angle from
 * straight out, to nothing straight behind it, rather than stopping it at its own plane, so what lies behind a strip's
 * wall at a slant still catches a little of it.</li>
 * </ul>
 * Each takes the light's colour, and its intensity times its fade as its brightness. Veil draws them from two buffers
 * it adds to the world's drawing (each pixel's own colour and the way its surface faces), which Luminel holds on from
 * the first frame drawn until another backend takes over: Veil turns them on and off itself as its lights come and go,
 * and each switch recompiles the game's shaders, a hitch each time.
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
     * How far behind a facing light its area light lies, in blocks, as our renderer's shader lifts a facing light
     * ({@code LUMINEL_FACING_LIFT}): a strip lying on a floor or a wall has that surface straight below its own plane,
     * where Veil's fade by the angle from straight out leaves nothing, a dark seam along the strip; moved back, the
     * surface lies before the light.
     */
    private static final double AREA_BEHIND = 0.5;
    /** How long a stretch has to be across its facing to have a way along, in blocks; shorter, it is a point. */
    private static final float SHORTEST_STRETCH = 1e-4F;
    /** How nearly straight up a facing may be for "up" still to give an area light a way along it, as a cosine. */
    private static final float NEARLY_UP = 0.9F;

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
    /** Whether Luminel holds Veil's buffers on. */
    private boolean buffersHeld;
    /** The main depth texture last asked for its format, and that format as Veil names it, null if Veil has none. */
    private int checkedDepth = -1;
    private FramebufferAttachmentDefinition.Format mainDepth;

    /** Has Veil draw this frame's lights, {@code main} the main render target, whose depth Veil copies. */
    void draw(RenderTarget main, List<? extends DrawnLight> lights) {
        if (!lights.isEmpty() && !buffersHeld) {
            VeilRenderSystem.renderer().enableBuffers(BUFFERS, DynamicBufferType.ALBEDO, DynamicBufferType.NORMAL);
            buffersHeld = true;
        }
        matchLightDepth(main);
        int point = 0;
        int area = 0;
        for (DrawnLight light : lights) {
            if (light.hasFacing()) {
                shineArea(kept(areas, area++, AreaLightData::new), light);
            } else {
                point = shinePoints(light, point);
            }
        }
        trim(points, point);
        trim(areas, area);
    }

    /** How many of Veil's lights stand for Luminel's, for the status command. */
    String report() {
        return points.size() + " point lights and " + areas.size() + " area lights in Veil's renderer";
    }

    /** Takes every light out of Veil's renderer and lets Veil's buffers go. */
    void release() {
        trim(points, 0);
        trim(areas, 0);
        if (buffersHeld) {
            VeilRenderSystem.renderer().disableBuffers(BUFFERS);
            buffersHeld = false;
        }
    }

    /** Places the points standing for a light facing every way, from the {@code first} kept; answers where they end. */
    private int shinePoints(DrawnLight light, int first) {
        int count = StretchPoints.count(light);
        for (int index = 0; index < count; index++) {
            StretchPoints.place(light, index, count, at);
            PointLightData point = kept(points, first + index, PointLightData::new);
            point.setPosition(at[0], at[1], at[2]).setRadius(light.reach());
            shine(point, light);
        }
        return first + count;
    }

    /**
     * Places an area light for a light facing one way: its middle half way along the stretch and {@link #AREA_BEHIND}
     * behind it, its length along the stretch (or any way across the facing, for a point) and its face turned to the
     * facing. Veil turns a point in the world into the light's own frame with its orientation: its length along x,
     * across it y, the way it shines z.
     */
    private void shineArea(AreaLightData area, DrawnLight light) {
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
        area.getOrientationMutable().setFromNormalized(turn.set(along, across, out)).conjugate();
        area.setSize(length / 2, 0).setAngle(FACING_ANGLE).setDistance(light.reach());
        shine(area, light);
        // Last, as only the position marks the light changed for Veil 4.3, its orientation with it.
        area.getPositionMutable().set((light.x1() + light.x2()) / 2 - light.facingX() * AREA_BEHIND,
            (light.y1() + light.y2()) / 2 - light.facingY() * AREA_BEHIND,
            (light.z1() + light.z2()) / 2 - light.facingZ() * AREA_BEHIND);
    }

    /** Gives one of Veil's lights the light's colour, and its intensity times its fade as brightness. */
    private static void shine(LightData data, DrawnLight light) {
        data.setColor(light.red(), light.green(), light.blue());
        data.setBrightness(light.intensity() * light.fade());
    }

    /** The light data of the {@code index}th light kept, adding one to Veil's renderer when there are not so many. */
    private <T extends LightData> T kept(List<LightRenderHandle<T>> kept, int index, Supplier<T> make) {
        if (index == kept.size()) {
            kept.add(renderer.addLight(make.get()));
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
}
