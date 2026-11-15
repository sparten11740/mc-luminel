package dev.luminel.render;

//? if <26.3 {
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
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
import dev.luminel.api.Light;
import dev.luminel.backend.Backend;
import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Frame;
import dev.luminel.lights.LightKind;
import java.util.List;
import java.util.Set;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
//? if <26.2 {
import java.util.OptionalInt;
//?} else
/*import java.util.Optional;*/

/**
 * Our own backend on 1.21.11, 26.1 and 26.2: lights the opaque world from its depth buffer alone, in one full-screen
 * pass after the opaque terrain and entities are drawn. Each pixel's position comes back from its depth and the
 * game's own projection buffer, inverted in the shader so it carries the view bobbing the depth was drawn with, its
 * normal from the positions of its neighbours, and every light in reach adds to it, blended into the main colour
 * target. Every light is drawn as the stretch between its ends, lit from the nearest point of it, so a point light is
 * a stretch of no length and a segment light is drawn whole. Nothing of the game's own terrain shaders is touched, so
 * it draws the same under Sodium; and knowing nothing but depth, it cannot tell that a wall stands between a light and
 * a surface, so light passes through walls until occlusion is added.
 */
public final class DepthLightRenderer implements Backend {
    /** The most lights the pass takes in one frame: 256 lights fill a 16 KB uniform block, which every GPU allows. */
    public static final int MAX_LIGHTS = 256;
    /** The frame's uniform block in bytes: the screen's size, the number of lights and the depth conventions. */
    private static final int FRAME_BYTES = new Std140SizeCalculator().putVec2().putInt().putInt().putFloat().get();
    /** The lights' uniform block in bytes: four vec4s a light (each end, the colour, the facing). */
    private static final int LIGHT_BYTES = new Std140SizeCalculator().putVec4().putVec4().putVec4().putVec4().get();
    private static final int LIGHTS_BYTES = LIGHT_BYTES * MAX_LIGHTS;
    /** The usage of the uniform block's buffers: a uniform buffer written by mapping it. */
    private static final int UNIFORM_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE;
    /** The usage of the scene copy: a texture to sample that the colour target is copied into. */
    private static final int SCENE_COPY_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
    /** The depth the depth buffer is cleared to, where nothing was drawn: 26.2 draws depth reversed, near at 1. */
    //? if <26.2 {
    private static final float FAR_DEPTH = 1F;
    //?} else
    /*private static final float FAR_DEPTH = 0F;*/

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
        if (target.getColorTextureView() == null || target.getDepthTextureView() == null || projection == null) {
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
        //? if <26.2 {
        try (RenderPass pass = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            OptionalInt.empty())) {
        //?} else {
        /*try (RenderPass pass = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            Optional.empty())) {
        *///?}
            pass.setPipeline(LightPipelines.of(mode));
            pass.setUniform(LightPipelines.PROJECTION_UNIFORM, projection);
            pass.setUniform(LightPipelines.FRAME_UNIFORM, frameUniforms.currentBuffer());
            pass.setUniform(LightPipelines.LIGHTS_UNIFORM, lightUniforms.currentBuffer());
            pass.bindTexture(LightPipelines.DEPTH_SAMPLER, target.getDepthTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            if (mode.readsScene()) {
                pass.bindTexture(LightPipelines.SCENE_SAMPLER, sceneCopyView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            }
            //? if <26.2 {
            pass.draw(0, 3);
            //?} else
            /*pass.draw(3, 1, 0, 0);*/
        }
        timer.end(encoder);
        frameUniforms.rotate();
        lightUniforms.rotate();
    }

    @Override
    public String report() {
        return timer.report();
    }

    /**
     * Fills this frame's uniform block: the screen's size, how many lights there are, whether the depth buffer holds
     * clip-space depth as it is, and the depth where nothing was drawn.
     */
    private void writeFrame(CommandEncoder encoder, Frame frame, int count) {
        //? if <26.2 {
        try (GpuBuffer.MappedView view = encoder.mapBuffer(frameUniforms.currentBuffer(), false, true)) {
        //?} else
        /*try (GpuBufferSlice.MappedView view = frameUniforms.currentBuffer().map(false, true)) {*/
            Std140Builder.intoBuffer(view.data())
                .putVec2(frame.target().width, frame.target().height)
                .putInt(count)
                .putInt(depthZeroToOne() ? 1 : 0)
                .putFloat(FAR_DEPTH);
        }
    }

    /**
     * Whether the device's depth buffer holds clip-space depth as it is, from 0 to 1, as Vulkan's does and OpenGL's
     * with clip control on 26.2; OpenGL before 26.2 moves it from -1..1.
     */
    private static boolean depthZeroToOne() {
        //? if <26.2 {
        return false;
        //?} else
        /*return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();*/
    }

    /**
     * Fills the lights' uniform block, four vec4s a light in view space, packed as the shared shader include
     * ({@code luminel:lighting.glsl}) reads them: one end with the reach, then the other end, then the colour times
     * its intensity and fade, then its facing, zero for a light facing every way. Each end is taken relative to the
     * camera in doubles before it becomes a float, so a light far out keeps its place.
     */
    private void writeLights(CommandEncoder encoder, Frame frame, List<? extends DrawnLight> taken) {
        Matrix4fc modelView = frame.modelView();
        Vec3 camera = frame.cameraPos();
        Vector3f end = new Vector3f();
        Vector3f facing = new Vector3f();
        //? if <26.2 {
        try (GpuBuffer.MappedView view = encoder.mapBuffer(lightUniforms.currentBuffer(), false, true)) {
        //?} else
        /*try (GpuBufferSlice.MappedView view = lightUniforms.currentBuffer().map(false, true)) {*/
            Std140Builder builder = Std140Builder.intoBuffer(view.data());
            for (DrawnLight light : taken) {
                modelView.transformPosition(end.set(light.x1() - camera.x, light.y1() - camera.y,
                    light.z1() - camera.z));
                builder.putVec4(end.x, end.y, end.z, light.reach());
                modelView.transformPosition(end.set(light.x2() - camera.x, light.y2() - camera.y,
                    light.z2() - camera.z));
                builder.putVec4(end.x, end.y, end.z, 0F);
                float strength = light.intensity() * light.fade();
                builder.putVec4(light.red() * strength, light.green() * strength, light.blue() * strength, 0F);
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
            sceneCopy = device.createTexture(() -> "Luminel scene copy", SCENE_COPY_USAGE, colour.getFormat(),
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
