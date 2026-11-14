package dev.lightspike.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import dev.lightspike.api.PointLight;
import dev.lightspike.backend.Backend;
import dev.lightspike.backend.Frame;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Our own backend: lights the opaque world from its depth buffer alone, in one full-screen pass after the terrain is
 * drawn. Each pixel's position comes back from its depth and the inverse projection, its normal from the positions of
 * its neighbours, and every light in reach adds to it, blended into the main colour target. Nothing of the game's own
 * terrain shaders is touched, so it draws the same under Sodium; and knowing nothing but depth, it cannot tell that a
 * wall stands between a light and a surface, so light passes through walls until occlusion is added.
 */
public final class DepthLightRenderer implements Backend {
    /** The most lights the pass takes in one frame; the nearest win. 256 lights are 8 KB of uniform block. */
    public static final int MAX_LIGHTS = 256;
    /** The uniform block's size in bytes: its header, then two vec4s a light (position and radius, colour). */
    private static final int HEADER_BYTES = new Std140SizeCalculator().putMat4f().putVec2().putInt().putFloat().get();
    private static final int LIGHT_BYTES = new Std140SizeCalculator().putVec4().putVec4().get();
    private static final int UNIFORM_BYTES = HEADER_BYTES + LIGHT_BYTES * MAX_LIGHTS;
    /** The usage of the uniform block's buffers: a uniform buffer written by mapping it. */
    private static final int UNIFORM_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE;
    /** The usage of the scene copy: a texture to sample that the colour target is copied into. */
    private static final int SCENE_COPY_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;

    private final ShapingSetting shaping;
    private final Map<Integer, PointLight> lights = new HashMap<>();
    private final PassTimer timer = new PassTimer();
    /** The uniform block, three deep so a frame never writes the buffer the one before still reads. */
    private MappableRingBuffer uniforms;
    private GpuTexture sceneCopy;
    private GpuTextureView sceneCopyView;

    public DepthLightRenderer(ShapingSetting shaping) {
        this.shaping = shaping;
    }

    @Override
    public String name() {
        return "depth";
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public void add(int id, PointLight light) {
        lights.put(id, light);
    }

    @Override
    public void update(int id, PointLight light) {
        lights.put(id, light);
    }

    @Override
    public void remove(int id) {
        lights.remove(id);
    }

    @Override
    public void clear() {
        lights.clear();
    }

    @Override
    public void draw(Frame frame) {
        if (lights.isEmpty()) {
            timer.forget();
            return;
        }
        RenderTarget target = frame.target();
        if (target.getColorTextureView() == null || target.getDepthTextureView() == null) {
            return;
        }
        List<PointLight> nearest = nearest(frame.cameraPos());
        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();
        if (uniforms == null) {
            uniforms = new MappableRingBuffer(() -> "Lightspike lights", UNIFORM_USAGE, UNIFORM_BYTES);
        }
        writeUniforms(encoder, frame, nearest);
        Shaping mode = shaping.current();
        if (mode.readsScene()) {
            copyScene(device, encoder, target);
        }
        timer.begin(encoder);
        try (RenderPass pass = encoder.createRenderPass(() -> "Lightspike depth lights", target.getColorTextureView(),
            OptionalInt.empty())) {
            pass.setPipeline(LightPipelines.of(mode));
            pass.setUniform(LightPipelines.LIGHTS_UNIFORM, uniforms.currentBuffer());
            pass.bindTexture(LightPipelines.DEPTH_SAMPLER, target.getDepthTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            if (mode.readsScene()) {
                pass.bindTexture(LightPipelines.SCENE_SAMPLER, sceneCopyView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            }
            pass.draw(0, 3);
        }
        timer.end(encoder);
        uniforms.rotate();
    }

    @Override
    public String report() {
        return timer.report();
    }

    /** The lights the pass takes this frame: all of them, or the {@link #MAX_LIGHTS} nearest the camera. */
    private List<PointLight> nearest(Vec3 camera) {
        List<PointLight> all = new ArrayList<>(lights.values());
        if (all.size() <= MAX_LIGHTS) {
            return all;
        }
        all.sort(Comparator.comparingDouble(light -> camera.distanceToSqr(light.x(), light.y(), light.z())));
        return all.subList(0, MAX_LIGHTS);
    }

    /** Fills this frame's uniform block: the inverse projection, the screen size, and the lights in view space. */
    private void writeUniforms(CommandEncoder encoder, Frame frame, List<PointLight> taken) {
        Matrix4f inverseProjection = frame.projection().invert(new Matrix4f());
        Vec3 camera = frame.cameraPos();
        Vector3f viewPosition = new Vector3f();
        try (GpuBuffer.MappedView view = encoder.mapBuffer(uniforms.currentBuffer(), false, true)) {
            Std140Builder builder = Std140Builder.intoBuffer(view.data())
                .putMat4f(inverseProjection)
                .putVec2(frame.target().width, frame.target().height)
                .putInt(taken.size())
                .putFloat(0F);
            for (PointLight light : taken) {
                viewPosition.set(light.x() - camera.x, light.y() - camera.y, light.z() - camera.z);
                frame.modelView().transformPosition(viewPosition);
                builder.putVec4(viewPosition.x, viewPosition.y, viewPosition.z, light.radius());
                builder.putVec4(light.red() * light.brightness(), light.green() * light.brightness(),
                    light.blue() * light.brightness(), 0F);
            }
        }
    }

    /** Copies the colour target into the scene copy, remade at the target's size, since a pass cannot read what it
     * writes. */
    private void copyScene(GpuDevice device, CommandEncoder encoder, RenderTarget target) {
        GpuTexture colour = target.getColorTexture();
        if (sceneCopy == null || sceneCopy.getWidth(0) != colour.getWidth(0)
            || sceneCopy.getHeight(0) != colour.getHeight(0)) {
            closeSceneCopy();
            sceneCopy = device.createTexture(() -> "Lightspike scene copy", SCENE_COPY_USAGE, TextureFormat.RGBA8,
                colour.getWidth(0), colour.getHeight(0), 1, 1);
            sceneCopyView = device.createTextureView(sceneCopy);
        }
        encoder.copyTextureToTexture(colour, sceneCopy, 0, 0, 0, 0, 0, colour.getWidth(0), colour.getHeight(0));
    }

    private void closeSceneCopy() {
        if (sceneCopyView != null) {
            sceneCopyView.close();
            sceneCopyView = null;
        }
        if (sceneCopy != null) {
            sceneCopy.close();
            sceneCopy = null;
        }
    }
}
