package dev.luminel.render;

//? if <26.1 {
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
import dev.luminel.api.Light;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import dev.luminel.backend.Backend;
import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Frame;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * Our own backend: lights the opaque world from its depth buffer alone, in one full-screen pass after the terrain is
 * drawn. Each pixel's position comes back from its depth and the inverse projection, its normal from the positions of
 * its neighbours, and every light in reach adds to it, blended into the main colour target. Every light is drawn as
 * the stretch between its ends, lit from the nearest point of it, so a point light is a stretch of no length and a
 * segment light is drawn whole. Nothing of the game's own terrain shaders is touched, so it draws the same under
 * Sodium; and knowing nothing but depth, it cannot tell that a wall stands between a light and a surface, so light
 * passes through walls until occlusion is added.
 */
public final class DepthLightRenderer implements Backend {
    /** The most lights the pass takes in one frame: 256 lights fill a 16 KB uniform block, which every GPU allows. */
    public static final int MAX_LIGHTS = 256;
    /** The kinds of light drawn: every kind, as a stretch between two ends. */
    private static final Set<Class<? extends Light>> KINDS = Set.of(PointLight.class, SegmentLight.class);
    /** The frame's uniform block in bytes: the inverse projection, the screen's size and the number of lights. */
    private static final int FRAME_BYTES = new Std140SizeCalculator().putMat4f().putVec2().putInt().putFloat().get();
    /** The lights' uniform block in bytes: four vec4s a light (each end, the colour, the facing). */
    private static final int LIGHT_BYTES = new Std140SizeCalculator().putVec4().putVec4().putVec4().putVec4().get();
    private static final int LIGHTS_BYTES = LIGHT_BYTES * MAX_LIGHTS;
    /** The usage of the uniform block's buffers: a uniform buffer written by mapping it. */
    private static final int UNIFORM_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE;
    /** The usage of the scene copy: a texture to sample that the colour target is copied into. */
    private static final int SCENE_COPY_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;

    private final ShapingSetting shaping;
    private final PassTimer timer = new PassTimer();
    /** The two uniform blocks, each three deep so a frame never writes the buffer the one before still reads. */
    private MappableRingBuffer frameUniforms;
    private MappableRingBuffer lightUniforms;
    private GpuTexture sceneCopy;
    private GpuTextureView sceneCopyView;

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
        return KINDS;
    }

    @Override
    public void draw(Frame frame, List<? extends DrawnLight> lights) {
        if (lights.isEmpty()) {
            timer.forget();
            return;
        }
        RenderTarget target = frame.target();
        if (target.getColorTextureView() == null || target.getDepthTextureView() == null) {
            return;
        }
        List<? extends DrawnLight> taken = lights.subList(0, Math.min(lights.size(), MAX_LIGHTS));
        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();
        if (frameUniforms == null) {
            frameUniforms = new MappableRingBuffer(() -> "Luminel frame", UNIFORM_USAGE, FRAME_BYTES);
            lightUniforms = new MappableRingBuffer(() -> "Luminel lights", UNIFORM_USAGE, LIGHTS_BYTES);
        }
        writeFrame(encoder, frame, taken.size());
        writeLights(encoder, frame, taken);
        Shaping mode = shaping.current();
        timer.begin(encoder);
        if (mode.readsScene()) {
            copyScene(device, encoder, target);
        }
        try (RenderPass pass = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            OptionalInt.empty())) {
            pass.setPipeline(LightPipelines.of(mode));
            pass.setUniform(LightPipelines.FRAME_UNIFORM, frameUniforms.currentBuffer());
            pass.setUniform(LightPipelines.LIGHTS_UNIFORM, lightUniforms.currentBuffer());
            pass.bindTexture(LightPipelines.DEPTH_SAMPLER, target.getDepthTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            if (mode.readsScene()) {
                pass.bindTexture(LightPipelines.SCENE_SAMPLER, sceneCopyView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            }
            pass.draw(0, 3);
        }
        timer.end(encoder);
        frameUniforms.rotate();
        lightUniforms.rotate();
    }

    @Override
    public String report() {
        return timer.report();
    }

    /** Fills this frame's uniform block: the inverse projection, the screen's size and how many lights there are. */
    private void writeFrame(CommandEncoder encoder, Frame frame, int count) {
        Matrix4f inverseProjection = frame.projection().invert(new Matrix4f());
        try (GpuBuffer.MappedView view = encoder.mapBuffer(frameUniforms.currentBuffer(), false, true)) {
            Std140Builder.intoBuffer(view.data())
                .putMat4f(inverseProjection)
                .putVec2(frame.target().width, frame.target().height)
                .putInt(count)
                .putFloat(0F);
        }
    }

    /**
     * Fills the lights' uniform block, four vec4s a light, in view space: one end with the reach, then the other end,
     * then the colour times its intensity and fade with whether it faces one way, then its facing. Each end is taken
     * relative to the camera in doubles before it becomes a float, so a light far out keeps its place.
     */
    private void writeLights(CommandEncoder encoder, Frame frame, List<? extends DrawnLight> taken) {
        Matrix4fc modelView = frame.modelView();
        Vec3 camera = frame.cameraPos();
        Vector3f end = new Vector3f();
        Vector3f facing = new Vector3f();
        try (GpuBuffer.MappedView view = encoder.mapBuffer(lightUniforms.currentBuffer(), false, true)) {
            Std140Builder builder = Std140Builder.intoBuffer(view.data());
            for (DrawnLight light : taken) {
                modelView.transformPosition(end.set(light.x1() - camera.x, light.y1() - camera.y,
                    light.z1() - camera.z));
                builder.putVec4(end.x, end.y, end.z, light.reach());
                modelView.transformPosition(end.set(light.x2() - camera.x, light.y2() - camera.y,
                    light.z2() - camera.z));
                builder.putVec4(end.x, end.y, end.z, 0F);
                float strength = light.intensity() * light.fade();
                builder.putVec4(light.red() * strength, light.green() * strength, light.blue() * strength,
                    light.hasFacing() ? 1F : 0F);
                facing.set(light.facingX(), light.facingY(), light.facingZ());
                modelView.transformDirection(facing);
                builder.putVec4(facing.x, facing.y, facing.z, 0F);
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
            sceneCopy = device.createTexture(() -> "Luminel scene copy", SCENE_COPY_USAGE, TextureFormat.RGBA8,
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
//?}
