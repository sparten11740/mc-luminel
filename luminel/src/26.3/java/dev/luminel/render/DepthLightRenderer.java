package dev.luminel.render;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.luminel.Luminel;
import dev.luminel.api.Light;
import dev.luminel.backend.Backend;
import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Frame;
import dev.luminel.lights.LightKind;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;

/**
 * Our own backend on 26.3's GPU API: lights the world from its depth buffer alone, in one full-screen pass once the
 * level's main pass is drawn. Each pixel's position comes back from its depth and the game's own projection buffer,
 * inverted in the shader so it carries the view bobbing the depth was drawn with, its normal from the positions of its
 * neighbours, and every light in reach adds to it, blended into the main colour target. Every light is drawn as the
 * stretch between its ends, lit from the nearest point of it. The game's main pass is one render pass from the opaque
 * terrain to the translucent, which nothing may open another pass inside of, and the depth cannot be read while that
 * pass draws into it; so the lights go on after it, over translucent terrain too. Knowing nothing but depth, light
 * passes through walls until occlusion is added.
 */
public final class DepthLightRenderer implements Backend {
    /** The most lights the pass takes in one frame: 256 lights fill a 16 KB uniform block, which every GPU allows. */
    public static final int MAX_LIGHTS = 256;
    /** The frame's uniform block in bytes: the screen's size and the number of lights. */
    private static final int FRAME_BYTES = new Std140SizeCalculator().putVec2().putInt().putFloat().get();
    /** The lights' uniform block in bytes: four vec4s a light (each end, the colour, the facing). */
    private static final int LIGHT_BYTES = new Std140SizeCalculator().putVec4().putVec4().putVec4().putVec4().get();
    private static final int LIGHTS_BYTES = LIGHT_BYTES * MAX_LIGHTS;
    /** The usage of the uniform blocks' buffers: a uniform buffer written by copying into it. */
    private static final int UNIFORM_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST;
    /** The usage of the scene copy: a texture to sample that the colour target is copied into. */
    private static final int SCENE_COPY_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;

    private final ShapingSetting shaping;
    private final PassTimer timer = new PassTimer();
    /** The lights as written each frame, kept to spare an allocation a frame. */
    private final ByteBuffer lightData = ByteBuffer.allocateDirect(LIGHTS_BYTES).order(ByteOrder.nativeOrder());
    /** The two uniform blocks. Each is written in the command stream before the pass reads it, so one is enough. */
    private GpuBuffer frameUniform;
    private GpuBuffer lightUniform;
    private GpuTexture sceneCopy;
    private GpuTextureView sceneCopyView;
    /** Whether a main target of another colour format has been logged, which is done once. */
    private boolean warnedFormat;

    public DepthLightRenderer(ShapingSetting shaping) {
        this.shaping = shaping;
    }

    @Override
    public String id() {
        return "depth";
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public int maxLights() {
        return MAX_LIGHTS;
    }

    @Override
    public Set<Class<? extends Light>> kinds() {
        return LightKind.all();
    }

    @Override
    public void draw(Frame frame, List<? extends DrawnLight> lights) {
        if (lights.isEmpty()) {
            timer.forget();
            return;
        }
        RenderTarget target = frame.target();
        GpuBufferSlice projection = RenderSystem.getProjectionMatrixBuffer();
        if (!drawable(target) || projection == null) {
            return;
        }
        List<? extends DrawnLight> taken = lights.subList(0, Math.min(lights.size(), MAX_LIGHTS));
        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();
        if (frameUniform == null) {
            frameUniform = device.createBuffer(() -> "Luminel frame", UNIFORM_USAGE, FRAME_BYTES);
            lightUniform = device.createBuffer(() -> "Luminel lights", UNIFORM_USAGE, LIGHTS_BYTES);
        }
        writeFrame(encoder, target, taken.size());
        writeLights(encoder, frame, taken);
        Shaping mode = shaping.current();
        timer.begin(encoder);
        if (mode.readsScene()) {
            copyScene(device, encoder, target);
        }
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (RenderPass pass = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(LightPipelines.of(mode)));
            pass.setUniform(LightPipelines.PROJECTION_UNIFORM, projection);
            pass.setUniform(LightPipelines.FRAME_UNIFORM, frameUniform);
            pass.setUniform(LightPipelines.LIGHTS_UNIFORM, lightUniform);
            pass.setUniform(LightPipelines.DEPTH_SAMPLER, target.getDepthTextureView(), nearest);
            if (mode.readsScene()) {
                pass.setUniform(LightPipelines.SCENE_SAMPLER, sceneCopyView, nearest);
            }
            pass.draw(3, 1, 0, 0);
        }
        timer.end(encoder);
    }

    @Override
    public String report() {
        return timer.report();
    }

    /**
     * Whether the pass can draw into the target: it must hold both colour and depth, its colour in the format the
     * pipelines are built for, since the game refuses a pipeline whose format differs from its target's.
     */
    private boolean drawable(RenderTarget target) {
        if (target.getColorTexture() == null || target.getDepthTextureView() == null) {
            return false;
        }
        if (target.getColorTexture().getFormat() == LightPipelines.TARGET_FORMAT) {
            return true;
        }
        if (!warnedFormat) {
            warnedFormat = true;
            Luminel.LOGGER.warn("The main target's colour is {}, not {}; the lights are not drawn",
                target.getColorTexture().getFormat(), LightPipelines.TARGET_FORMAT);
        }
        return false;
    }

    /** Fills this frame's uniform block: the screen's size and how many lights there are. */
    private void writeFrame(CommandEncoder encoder, RenderTarget target, int count) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = Std140Builder.onStack(stack, FRAME_BYTES)
                .putVec2(target.width, target.height)
                .putInt(count)
                .putFloat(0F)
                .get();
            encoder.writeToBuffer(frameUniform.slice(), data);
        }
    }

    /**
     * Fills the lights' uniform block, four vec4s a light in view space, packed as the shared shader include
     * ({@code luminel:lighting.glsl}) reads them: one end with the reach, then the other end, then the colour times
     * its intensity and fade, then its facing, zero for a light facing every way. Each end is taken relative to the
     * camera in doubles before it becomes a float, so a light far out keeps its place. Only the lights taken are
     * written; the shader reads no further.
     */
    private void writeLights(CommandEncoder encoder, Frame frame, List<? extends DrawnLight> taken) {
        Matrix4fc view = frame.modelView();
        Vec3 camera = frame.cameraPos();
        Vector3f end = new Vector3f();
        Vector3f facing = new Vector3f();
        lightData.clear();
        Std140Builder builder = Std140Builder.intoBuffer(lightData);
        for (DrawnLight light : taken) {
            view.transformPosition(end.set(light.x1() - camera.x, light.y1() - camera.y, light.z1() - camera.z));
            builder.putVec4(end.x, end.y, end.z, light.reach());
            view.transformPosition(end.set(light.x2() - camera.x, light.y2() - camera.y, light.z2() - camera.z));
            builder.putVec4(end.x, end.y, end.z, 0F);
            float strength = light.intensity() * light.fade();
            builder.putVec4(light.red() * strength, light.green() * strength, light.blue() * strength, 0F);
            view.transformDirection(facing.set(light.facingX(), light.facingY(), light.facingZ()));
            builder.putVec4(facing.x, facing.y, facing.z, 0F);
        }
        encoder.writeToBuffer(lightUniform.slice(0, (long) taken.size() * LIGHT_BYTES), builder.get());
    }

    /** Copies the colour target into the scene copy, remade at the target's size, since a pass cannot read what it
     * writes. */
    private void copyScene(GpuDevice device, CommandEncoder encoder, RenderTarget target) {
        GpuTexture colour = target.getColorTexture();
        int width = colour.getWidth(0);
        int height = colour.getHeight(0);
        if (sceneCopy == null || sceneCopy.getWidth(0) != width || sceneCopy.getHeight(0) != height) {
            closeSceneCopy();
            sceneCopy = device.createTexture(() -> "Luminel scene copy", SCENE_COPY_USAGE, colour.getFormat(), width,
                height, 1, 1);
            sceneCopyView = device.createTextureView(sceneCopy);
        }
        encoder.copyTextureToTexture(colour, sceneCopy, 0, 0, 0, 0, 0, width, height);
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
