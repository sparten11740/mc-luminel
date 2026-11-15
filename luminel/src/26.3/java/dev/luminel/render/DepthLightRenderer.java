package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.lwjgl.system.MemoryStack;

/**
 * Our own backend on 26.3's GPU API: lights the world from its depth buffer alone, in one pass once the level's main
 * pass is drawn, drawing the lights as quads over only the part of the screen they can reach ({@link LightVolume}),
 * lights crowding the same part sharing one ({@link LightQuads}), all of them in one instanced draw, so that a light
 * costs the pixels it covers rather than the whole screen. Each pixel's position comes back from its depth and the
 * game's own projection buffer, inverted in the shader so it carries the view bobbing the depth was drawn with; a pixel
 * beyond the reach of its quad's lights is let go there, and the rest take their normal from the positions of their
 * neighbours and the lights in reach, blended into the main colour target over the quads before, shaped by a copy of
 * the scene taken before the first and, in the default shaping, by the game's lightmap, which tells the colour of the
 * game's own light where each light hangs. Every light is drawn as the stretch between its ends, lit from the nearest
 * point of it. The game's main pass is one render pass from the opaque terrain to the translucent, which nothing may
 * open another pass inside of, and the depth cannot be read while that pass draws into it; so the lights go on after
 * it, over translucent terrain too. Depth alone cannot tell that a wall stands between a light and a surface, so each
 * light that asks for shadows is dimmed by its visibility volume, the share of it seen from each block round it, which
 * {@link VisibilityVolumes} works out on the CPU from the grid of blocks that stop light the client keeps; this
 * renderer holds them in one texture, uploading each volume as it is worked out, and the shader reads it once a light a
 * pixel.
 */
public final class DepthLightRenderer implements Backend {
    /** The usage of the uniform blocks' buffers: a uniform buffer written by copying into it. */
    private static final int UNIFORM_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST;
    /** The vertices of a light's quad: two triangles. */
    private static final int QUAD_VERTICES = 6;
    /**
     * The usage of the scene copy and of the volumes' texture: a texture to sample that the colour target is copied
     * into, or the volumes written into.
     */
    private static final int SAMPLED_COPY_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
    /** The depth the depth buffer is cleared to, where nothing was drawn: 26.3 draws depth reversed, near at 1. */
    private static final float FAR_DEPTH = 0F;
    /** How the overworld shades a block's face facing down and facing up, taken while no level is loaded. */
    private static final float OVERWORLD_DOWN_SHADE = 0.5F;
    private static final float OVERWORLD_UP_SHADE = 1F;

    private final ShapingSetting shaping;
    private final PassTimer timer = new PassTimer();
    /** The lights, their volumes and their shadows' entries as written each frame, kept to spare an allocation. */
    private final ByteBuffer lightData =
        ByteBuffer.allocateDirect(LightBlocks.LIGHTS_BYTES).order(ByteOrder.nativeOrder());
    private final ByteBuffer volumeData =
        ByteBuffer.allocateDirect(LightBlocks.VOLUMES_BYTES).order(ByteOrder.nativeOrder());
    private final ByteBuffer shadowData =
        ByteBuffer.allocateDirect(VisibilityVolumes.BLOCK_BYTES).order(ByteOrder.nativeOrder());
    /** The uniform blocks. Each is written in the command stream before the pass reads it, so one is enough. */
    private GpuBuffer frameUniform;
    private GpuBuffer lightUniform;
    private GpuBuffer volumeUniform;
    private GpuBuffer shadowUniform;
    private GpuTexture sceneCopy;
    private GpuTextureView sceneCopyView;
    /** The lights' visibility volumes, worked out on the CPU, and the texture holding them, made at their size. */
    private final VisibilityVolumes volumes = new VisibilityVolumes();
    private GpuTexture volumeTexture;
    private GpuTextureView volumeTextureView;
    /** The game's light round the camera, a byte a block, as {@link GameLightGrid} lays it out. */
    private GpuTexture gameLightTexture;
    private GpuTextureView gameLightTextureView;
    /** The grid last uploaded, so that a grid made anew is uploaded whole; null before the first. */
    private GameLightGrid uploadedGameLight;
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
        return LightBlocks.MAX_LIGHTS;
    }

    @Override
    public Set<Class<? extends Light>> kinds() {
        return LightKind.all();
    }

    @Override
    public boolean drawsShadows() {
        return true;
    }

    @Override
    public boolean needsGameLight() {
        return shaping.current().readsGameLight();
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
        List<? extends DrawnLight> taken = lights.subList(0, Math.min(lights.size(), LightBlocks.MAX_LIGHTS));
        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();
        if (frameUniform == null) {
            frameUniform = device.createBuffer(() -> "Luminel frame", UNIFORM_USAGE, LightBlocks.FRAME_BYTES);
            lightUniform = device.createBuffer(() -> "Luminel lights", UNIFORM_USAGE, LightBlocks.LIGHTS_BYTES);
            volumeUniform = device.createBuffer(() -> "Luminel volumes", UNIFORM_USAGE, LightBlocks.VOLUMES_BYTES);
            shadowUniform = device.createBuffer(() -> "Luminel shadows", UNIFORM_USAGE, VisibilityVolumes.BLOCK_BYTES);
        }
        volumes.frame(frame.occlusion(), taken, frame.cameraPos());
        int count = writeLights(encoder, frame, taken);
        if (count == 0) {
            timer.forget();
            return;
        }
        writeFrame(encoder, frame, count);
        uploadVolumes(device, encoder);
        Shaping mode = shaping.current();
        if (mode.readsGameLight()) {
            uploadGameLight(device, encoder, frame.gameLight());
        }
        timer.begin(encoder);
        copyScene(device, encoder, target);
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (RenderPass pass = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(LightPipelines.of(mode)));
            pass.setUniform(LightPipelines.PROJECTION_UNIFORM, projection);
            pass.setUniform(LightPipelines.FRAME_UNIFORM, frameUniform);
            pass.setUniform(LightPipelines.LIGHTS_UNIFORM, lightUniform);
            pass.setUniform(LightPipelines.VOLUMES_UNIFORM, volumeUniform);
            pass.setUniform(LightPipelines.SHADOWS_UNIFORM, shadowUniform);
            pass.setUniform(LightPipelines.VOLUME_SAMPLER, volumeTextureView,
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform(LightPipelines.DEPTH_SAMPLER, target.getDepthTextureView(), nearest);
            pass.setUniform(LightPipelines.SCENE_SAMPLER, sceneCopyView, nearest);
            if (mode.readsGameLight()) {
                pass.setUniform(LightPipelines.LIGHTMAP_SAMPLER, Minecraft.getInstance().gameRenderer.levelLightmap(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.setUniform(LightPipelines.GAME_LIGHT_SAMPLER, gameLightTextureView, nearest);
            }
            pass.draw(QUAD_VERTICES, count, 0, 0);
        }
        timer.end(encoder);
    }

    /**
     * The pass's times on the GPU, once any are timed, and what the visibility volumes and the game light's grid cost
     * the CPU.
     */
    @Override
    public String report() {
        String pass = timer.report();
        if (pass == null) {
            return null;
        }
        return pass + "; " + volumes.report() + (uploadedGameLight == null ? "" : "; " + uploadedGameLight.report());
    }

    /**
     * Makes the game light's texture the first time, and uploads the sections of the game's light changed since the
     * last frame, or every section of a grid made anew.
     */
    private void uploadGameLight(GpuDevice device, CommandEncoder encoder, GameLightGrid grid) {
        if (gameLightTexture == null) {
            gameLightTexture = device.createTexture(() -> "Luminel game light", SAMPLED_COPY_USAGE,
                GpuFormat.RGBA8_UNORM, GameLightGrid.TEXTURE_WIDTH, GameLightGrid.TEXTURE_HEIGHT, 1, 1);
            gameLightTextureView = device.createTextureView(gameLightTexture);
        }
        if (grid == null) {
            return;
        }
        if (grid != uploadedGameLight) {
            grid.uploadAllAgain();
            uploadedGameLight = grid;
        }
        grid.upload((x, y, width, height, texels) -> encoder.writeToTexture(gameLightTexture, texels, 0, 0, x, y,
            width, height));
    }

    /**
     * Makes the volumes' texture at the size they ask, again as they grow, and uploads the volumes worked out or
     * moved since the last frame.
     */
    private void uploadVolumes(GpuDevice device, CommandEncoder encoder) {
        if (volumeTexture == null || volumeTexture.getWidth(0) != volumes.textureWidth()
            || volumeTexture.getHeight(0) != volumes.textureHeight()) {
            closeVolumeTexture();
            volumeTexture = device.createTexture(() -> "Luminel visibility volumes", SAMPLED_COPY_USAGE,
                GpuFormat.RGBA8_UNORM, volumes.textureWidth(), volumes.textureHeight(), 1, 1);
            volumeTextureView = device.createTextureView(volumeTexture);
            volumes.uploadAllAgain();
        }
        volumes.upload((x, y, width, height, texels) -> encoder.writeToTexture(volumeTexture, texels, 0, 0, x, y,
            width, height));
    }

    private void closeVolumeTexture() {
        if (volumeTextureView != null) {
            volumeTextureView.close();
            volumeTextureView = null;
        }
        if (volumeTexture != null) {
            volumeTexture.close();
            volumeTexture = null;
        }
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

    /** Fills this frame's uniform block, as {@link LightBlocks} lays it out. */
    private void writeFrame(CommandEncoder encoder, Frame frame, int count) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.malloc(LightBlocks.FRAME_BYTES);
            LightBlocks.writeFrame(data, frame.target().width, frame.target().height, count, depthZeroToOne(),
                FAR_DEPTH, frame.modelView(), frame.cameraPos(), faceShade(false), faceShade(true));
            encoder.writeToBuffer(frameUniform.slice(), data.flip());
        }
    }

    /**
     * Whether the device's depth buffer holds clip-space depth as it is, from 0 to 1, as Vulkan's does and OpenGL's
     * with clip control; otherwise OpenGL moves it from -1..1. The game compiles its own shaders by the same answer.
     */
    private static boolean depthZeroToOne() {
        return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
    }

    /**
     * Fills the lights' uniform block, their volumes' and their shadows', as {@link LightBlocks} lays them out, with
     * the lights reaching anything in front of the camera; how many those are. Only the lights written are copied in,
     * an instance of the quads' draw each; the shaders read no further.
     */
    private int writeLights(CommandEncoder encoder, Frame frame, List<? extends DrawnLight> taken) {
        lightData.clear();
        volumeData.clear();
        shadowData.clear();
        int count = LightBlocks.writeLightsAndVolumes(lightData, volumeData, shadowData, volumes, frame.modelView(),
            frame.cameraPos(), taken, GameLight::texelOf);
        if (count > 0) {
            encoder.writeToBuffer(lightUniform.slice(0, (long) count * LightBlocks.LIGHT_BYTES), lightData.flip());
            encoder.writeToBuffer(volumeUniform.slice(0, (long) count * LightBlocks.VOLUME_BYTES), volumeData.flip());
            encoder.writeToBuffer(shadowUniform.slice(0, (long) count * VisibilityVolumes.ENTRY_BYTES),
                shadowData.flip());
        }
        return count;
    }

    /**
     * Copies the colour target into the scene copy, remade at the target's size, since a pass cannot read what it
     * writes: every mode shapes its light by the scene as it was before any light, the default by the headroom each
     * surface had left, so the copy is taken once a frame lights are drawn, before the first quad.
     */
    private void copyScene(GpuDevice device, CommandEncoder encoder, RenderTarget target) {
        GpuTexture colour = target.getColorTexture();
        int width = colour.getWidth(0);
        int height = colour.getHeight(0);
        if (sceneCopy == null || sceneCopy.getWidth(0) != width || sceneCopy.getHeight(0) != height) {
            closeSceneCopy();
            sceneCopy = device.createTexture(() -> "Luminel scene copy", SAMPLED_COPY_USAGE, colour.getFormat(), width,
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

    /**
     * How the dimension shades a block's face facing up or down, as the game shades the level's blocks by its cardinal
     * lighting, which the shader takes out of what a surface shows with the game's light.
     */
    private static float faceShade(boolean up) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return up ? OVERWORLD_UP_SHADE : OVERWORLD_DOWN_SHADE;
        }
        return up ? level.cardinalLighting().up() : level.cardinalLighting().down();
    }
}
