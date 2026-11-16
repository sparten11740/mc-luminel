package dev.luminel.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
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
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MappableRingBuffer;
//? if <26.1 {
import net.minecraft.core.Direction;
//?}
//? if <26.2 {
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
//?} else {
/*import com.mojang.blaze3d.GpuFormat;
import java.util.Optional;
*///?}

/**
 * Our own backend on 1.21.11, 26.1 and 26.2: lights the opaque world from its depth buffer alone, in one pass after the
 * opaque terrain and entities are drawn, drawing the lights with one quad over only the part of the screen they can
 * reach ({@link LightVolume}), each pixel of it trying the lights that reach round the camera and those its tile lists
 * ({@link TiledLights}), so that a pixel rebuilds its position and normal once however many lights crowd it and a light
 * costs the pixels of the tiles it reaches rather than the whole screen. Each pixel's position comes back from its
 * depth and the game's own projection buffer, inverted in the shader so it carries the view bobbing the depth was drawn
 * with; a pixel beyond the reach of its lights is let go there, and the rest take their normal from the positions of
 * their neighbours and the lights in reach, blended into the main colour target, shaped by a copy of the scene taken
 * before the first and, in the default shaping, by the game's lightmap, which tells the colour of the game's own light
 * where each light hangs. Every light is drawn as the stretch between its ends, lit from the nearest point of it, so a
 * point light is a stretch of no length and a segment light is drawn whole. Nothing of the game's own terrain shaders
 * is touched, so it draws the same under Sodium. Depth alone cannot tell that a wall stands between a light and a
 * surface, so each light that asks for shadows is dimmed by its visibility volume, the share of it seen from each block
 * round it, which {@link VisibilityVolumes} works out on the CPU from the grid of blocks that stop light the client
 * keeps; this renderer holds them in one texture, uploading each volume as it is worked out, and the shader reads it
 * once a light a pixel.
 */
public final class DepthLightRenderer implements Backend {
    /** The usage of the uniform blocks' buffers: a uniform buffer written by mapping it. */
    private static final int UNIFORM_USAGE = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE;
    /** The vertices of the quad the lights are drawn with: two triangles. */
    private static final int QUAD_VERTICES = 6;
    /**
     * The usage of the scene copy and of the volumes' texture: a texture to sample that the colour target is copied
     * into, or the volumes written into.
     */
    private static final int SAMPLED_COPY_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
    /** The depth the depth buffer is cleared to, where nothing was drawn: 26.2 draws depth reversed, near at 1. */
    //? if <26.2 {
    private static final float FAR_DEPTH = 1F;
    //?} else
    /*private static final float FAR_DEPTH = 0F;*/
    /** How the overworld shades a block's face facing down and facing up, taken while no level is loaded. */
    private static final float OVERWORLD_DOWN_SHADE = 0.5F;
    private static final float OVERWORLD_UP_SHADE = 1F;

    private final ShapingSetting shaping;
    private final PassTimer timer = new PassTimer();
    /** The uniform blocks, each three deep so a frame never writes the buffer the one before still reads. */
    private MappableRingBuffer frameUniforms;
    private MappableRingBuffer lightUniforms;
    private MappableRingBuffer quadUniforms;
    private GpuTexture sceneCopy;
    private GpuTextureView sceneCopyView;
    /** Each light's entry for its visibility volume, three deep as the other blocks. */
    private MappableRingBuffer shadowUniforms;
    /** The lights' visibility volumes, worked out on the CPU, and the texture holding them, made at their size. */
    private final VisibilityVolumes volumes = new VisibilityVolumes();
    private GpuTexture volumeTexture;
    private GpuTextureView volumeTextureView;
    /** The frame's lights laid out for the one quad, and the texture its tiles list them in, written each frame. */
    private final TiledLights tiled = new TiledLights();
    private final ByteBuffer tileTexels = ByteBuffer.allocateDirect(TiledLights.BYTES);
    private GpuTexture tileTexture;
    private GpuTextureView tileTextureView;
    /** The game's light round the camera, a byte a block, as {@link GameLightGrid} lays it out. */
    private GpuTexture gameLightTexture;
    private GpuTextureView gameLightTextureView;
    /** The grid last uploaded, so that a grid made anew is uploaded whole; null before the first. */
    private GameLightGrid uploadedGameLight;
    /**
     * The game's light without the blocks lights stand in for, a second texture as the first, the grid last uploaded
     * into it, and the stand-ins the last frame was handed, for the report.
     */
    private GpuTexture withoutTexture;
    private GpuTextureView withoutTextureView;
    private GameLightGrid uploadedWithout;
    private StandIns standIns;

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

    /** A light with shadows waiting for its first visibility volume shows nothing yet. */
    @Override
    public boolean showed(DrawnLight light) {
        return !volumes.waiting(light);
    }

    @Override
    public boolean needsGameLight() {
        return shaping.current().readsGameLight();
    }

    @Override
    public boolean drawsOntoPicture() {
        return true;
    }

    /** The default shaping has lights stand in, as it alone reads the game's light. */
    @Override
    public boolean drawsStandIns() {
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
        if (target.getColorTextureView() == null || target.getDepthTextureView() == null || projection == null) {
            return;
        }
        List<? extends DrawnLight> taken = lights.subList(0, Math.min(lights.size(), LightBlocks.MAX_LIGHTS));
        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();
        if (frameUniforms == null) {
            frameUniforms = new MappableRingBuffer(() -> "Luminel frame", UNIFORM_USAGE, LightBlocks.FRAME_BYTES);
            lightUniforms = new MappableRingBuffer(() -> "Luminel lights", UNIFORM_USAGE, LightBlocks.LIGHTS_BYTES);
            quadUniforms = new MappableRingBuffer(() -> "Luminel quad", UNIFORM_USAGE, LightBlocks.QUAD_BYTES);
            shadowUniforms = new MappableRingBuffer(() -> "Luminel shadows", UNIFORM_USAGE,
                VisibilityVolumes.BLOCK_BYTES);
        }
        volumes.frame(frame.occlusion(), taken, frame.cameraPos());
        int count = writeLights(encoder, frame, taken);
        if (count == 0) {
            timer.forget();
            return;
        }
        writeFrame(encoder, frame, count);
        uploadVolumes(device, encoder);
        uploadTiles(device, encoder);
        Shaping mode = shaping.current();
        if (mode.readsGameLight()) {
            uploadGameLight(device, encoder, frame.gameLight());
        }
        GameLightGrid without = mode.readsGameLight() && frame.standIns() != null ? frame.standIns().grid() : null;
        boolean standIn = without != null;
        if (standIn) {
            uploadWithout(device, encoder, without);
        }
        standIns = frame.standIns();
        timer.begin(encoder);
        copyScene(device, encoder, target);
        //? if <26.2 {
        try (RenderPass pass = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            OptionalInt.empty())) {
        //?} else {
        /*try (RenderPass pass = encoder.createRenderPass(() -> "Luminel depth lights", target.getColorTextureView(),
            Optional.empty())) {
        *///?}
            pass.setPipeline(standIn ? LightPipelines.standIn() : LightPipelines.of(mode));
            pass.setUniform(LightPipelines.PROJECTION_UNIFORM, projection);
            pass.setUniform(LightPipelines.FRAME_UNIFORM, frameUniforms.currentBuffer());
            pass.setUniform(LightPipelines.LIGHTS_UNIFORM, lightUniforms.currentBuffer());
            pass.setUniform(LightPipelines.QUAD_UNIFORM, quadUniforms.currentBuffer());
            pass.setUniform(LightPipelines.SHADOWS_UNIFORM, shadowUniforms.currentBuffer());
            pass.bindTexture(LightPipelines.VOLUME_SAMPLER, volumeTextureView,
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.bindTexture(LightPipelines.DEPTH_SAMPLER, target.getDepthTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.bindTexture(LightPipelines.SCENE_SAMPLER, sceneCopyView,
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            if (mode.readsGameLight()) {
                pass.bindTexture(LightPipelines.LIGHTMAP_SAMPLER, lightmap(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.bindTexture(LightPipelines.GAME_LIGHT_SAMPLER, gameLightTextureView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            }
            if (standIn) {
                pass.bindTexture(LightPipelines.GAME_LIGHT_WITHOUT_SAMPLER, withoutTextureView,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            }
            pass.bindTexture(LightPipelines.TILE_SAMPLER, tileTextureView,
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            drawQuad(pass);
        }
        timer.end(encoder);
        frameUniforms.rotate();
        lightUniforms.rotate();
        quadUniforms.rotate();
        shadowUniforms.rotate();
    }

    /**
     * Draws the quad, six vertices the vertex shader places from their numbers alone. Before 26.2 such a draw goes
     * through an index buffer, the game's own of indices counting up; from 26.2 it needs none.
     */
    private static void drawQuad(RenderPass pass) {
        //? if <26.2 {
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.TRIANGLES);
        pass.setIndexBuffer(indices.getBuffer(QUAD_VERTICES), indices.type());
        pass.drawIndexed(0, 0, QUAD_VERTICES, 1);
        //?} else
        /*pass.draw(QUAD_VERTICES, 1, 0, 0);*/
    }

    /**
     * The game's lightmap as the level was drawn with it this frame, a texel for each block and sky light level, which
     * the default shaping reads to take the game's own light out of what a surface shows; 26.1 renamed its class and
     * hands its view from the game renderer.
     */
    private static GpuTextureView lightmap() {
        //? if <26.1 {
        return Minecraft.getInstance().gameRenderer.lightTexture().getTextureView();
        //?} else
        /*return Minecraft.getInstance().gameRenderer.levelLightmap();*/
    }

    /** The pass's times on the GPU, once any are timed, and what the visibility volumes cost the CPU. */
    @Override
    public String report() {
        String pass = timer.report();
        if (pass == null) {
            return null;
        }
        return pass + "; " + volumes.report() + (uploadedGameLight == null ? "" : "; " + uploadedGameLight.report())
            + (standIns == null ? "" : "; " + standIns.report());
    }

    /**
     * Makes the volumes' texture at the size they ask, again as they grow, and uploads the volumes worked out or
     * moved since the last frame.
     */
    private void uploadVolumes(GpuDevice device, CommandEncoder encoder) {
        if (volumeTexture == null || volumeTexture.getWidth(0) != volumes.textureWidth()
            || volumeTexture.getHeight(0) != volumes.textureHeight()) {
            if (volumeTexture != null) {
                volumeTextureView.close();
                volumeTexture.close();
            }
            //? if <26.2 {
            volumeTexture = device.createTexture(() -> "Luminel visibility volumes", SAMPLED_COPY_USAGE,
                TextureFormat.RGBA8, volumes.textureWidth(), volumes.textureHeight(), 1, 1);
            //?} else {
            /*volumeTexture = device.createTexture(() -> "Luminel visibility volumes", SAMPLED_COPY_USAGE,
                GpuFormat.RGBA8_UNORM, volumes.textureWidth(), volumes.textureHeight(), 1, 1);
            *///?}
            volumeTextureView = device.createTextureView(volumeTexture);
            volumes.uploadAllAgain();
        }
        volumes.upload((x, y, width, height, texels) -> writeVolume(encoder, x, y, width, height, texels));
    }

    /**
     * Makes the game light's texture the first time, and uploads the sections of the game's light changed since the
     * last frame, or every section of a grid made anew.
     */
    private void uploadGameLight(GpuDevice device, CommandEncoder encoder, GameLightGrid grid) {
        if (gameLightTexture == null) {
            //? if <26.2 {
            gameLightTexture = device.createTexture(() -> "Luminel game light", SAMPLED_COPY_USAGE,
                TextureFormat.RGBA8, GameLightGrid.TEXTURE_WIDTH, GameLightGrid.TEXTURE_HEIGHT, 1, 1);
            //?} else {
            /*gameLightTexture = device.createTexture(() -> "Luminel game light", SAMPLED_COPY_USAGE,
                GpuFormat.RGBA8_UNORM, GameLightGrid.TEXTURE_WIDTH, GameLightGrid.TEXTURE_HEIGHT, 1, 1);
            *///?}
            gameLightTextureView = device.createTextureView(gameLightTexture);
            uploadedGameLight = null;
        }
        if (grid == null) {
            return;
        }
        if (grid != uploadedGameLight) {
            grid.uploadAllAgain();
            uploadedGameLight = grid;
        }
        grid.upload((x, y, width, height, texels) -> writeGameLight(encoder, x, y, width, height, texels));
    }

    /** Writes one section's rectangle into the game light's texture. */
    private void writeGameLight(CommandEncoder encoder, int x, int y, int width, int height, ByteBuffer texels) {
        writeGameLight(encoder, gameLightTexture, x, y, width, height, texels);
    }

    /** Writes one section's rectangle into a texture laid out as the game light's. */
    private static void writeGameLight(CommandEncoder encoder, GpuTexture texture, int x, int y, int width, int height,
        ByteBuffer texels) {
        //? if <26.2 {
        encoder.writeToTexture(texture, texels, NativeImage.Format.RGBA, 0, 0, x, y, width, height);
        //?} else
        /*encoder.writeToTexture(texture, texels, 0, 0, x, y, width, height);*/
    }

    /**
     * Makes the second texture the first time, and uploads the sections of the game's light without the blocks lights
     * stand in for changed since the last frame, or every section of a grid made anew.
     */
    private void uploadWithout(GpuDevice device, CommandEncoder encoder, GameLightGrid grid) {
        if (withoutTexture == null) {
            //? if <26.2 {
            withoutTexture = device.createTexture(() -> "Luminel game light without stand-ins", SAMPLED_COPY_USAGE,
                TextureFormat.RGBA8, GameLightGrid.TEXTURE_WIDTH, GameLightGrid.TEXTURE_HEIGHT, 1, 1);
            //?} else {
            /*withoutTexture = device.createTexture(() -> "Luminel game light without stand-ins", SAMPLED_COPY_USAGE,
                GpuFormat.RGBA8_UNORM, GameLightGrid.TEXTURE_WIDTH, GameLightGrid.TEXTURE_HEIGHT, 1, 1);
            *///?}
            withoutTextureView = device.createTextureView(withoutTexture);
            uploadedWithout = null;
        }
        if (grid != uploadedWithout) {
            grid.uploadAllAgain();
            uploadedWithout = grid;
        }
        grid.upload((x, y, width, height, texels) ->
            writeGameLight(encoder, withoutTexture, x, y, width, height, texels));
    }

    /**
     * Writes the tiles' texture, made the first time at the size that holds every light listed in every tile: the
     * rows this frame's tiles and their lists take.
     */
    private void uploadTiles(GpuDevice device, CommandEncoder encoder) {
        if (tileTexture == null) {
            //? if <26.2 {
            tileTexture = device.createTexture(() -> "Luminel light tiles", SAMPLED_COPY_USAGE, TextureFormat.RGBA8,
                TiledLights.WIDTH, TiledLights.HEIGHT, 1, 1);
            //?} else {
            /*tileTexture = device.createTexture(() -> "Luminel light tiles", SAMPLED_COPY_USAGE,
                GpuFormat.RGBA8_UNORM, TiledLights.WIDTH, TiledLights.HEIGHT, 1, 1);
            *///?}
            tileTextureView = device.createTextureView(tileTexture);
        }
        int rows = tiled.writeTexture(tileTexels.clear());
        tileTexels.flip();
        //? if <26.2 {
        encoder.writeToTexture(tileTexture, tileTexels, NativeImage.Format.RGBA, 0, 0, 0, 0, TiledLights.WIDTH, rows);
        //?} else
        /*encoder.writeToTexture(tileTexture, tileTexels, 0, 0, 0, 0, TiledLights.WIDTH, rows);*/
    }

    /** Writes one volume's rectangle into the volumes' texture. */
    private void writeVolume(CommandEncoder encoder, int x, int y, int width, int height, ByteBuffer texels) {
        //? if <26.2 {
        encoder.writeToTexture(volumeTexture, texels, NativeImage.Format.RGBA, 0, 0, x, y, width, height);
        //?} else
        /*encoder.writeToTexture(volumeTexture, texels, 0, 0, x, y, width, height);*/
    }

    /** Fills this frame's uniform block, as {@link LightBlocks} lays it out. */
    private void writeFrame(CommandEncoder encoder, Frame frame, int count) {
        //? if <26.2 {
        try (GpuBuffer.MappedView view = encoder.mapBuffer(frameUniforms.currentBuffer(), false, true)) {
        //?} else
        /*try (GpuBufferSlice.MappedView view = frameUniforms.currentBuffer().map(false, true)) {*/
            LightBlocks.writeFrame(view.data(), frame.target().width, frame.target().height, count, depthZeroToOne(),
                FAR_DEPTH, frame.shadows(), frame.modelView(), frame.cameraPos(), faceShade(false), faceShade(true),
                tiled);
        }
    }

    /**
     * How the dimension shades a block's face facing up or down, as the game shades the level's blocks, which the
     * shader takes out of what a surface shows with the game's light: 26.1 moved it from the level's shade by
     * direction to its cardinal lighting.
     */
    private static float faceShade(boolean up) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return up ? OVERWORLD_UP_SHADE : OVERWORLD_DOWN_SHADE;
        }
        //? if <26.1 {
        return level.getShade(up ? Direction.UP : Direction.DOWN, true);
        //?} else
        /*return up ? level.cardinalLighting().up() : level.cardinalLighting().down();*/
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
     * Fills the lights' uniform block and their shadows', and the quad's, as {@link LightBlocks} and
     * {@link TiledLights} lay them out, with the lights reaching anything in front of the camera; how many those are.
     */
    private int writeLights(CommandEncoder encoder, Frame frame, List<? extends DrawnLight> taken) {
        //? if <26.2 {
        try (GpuBuffer.MappedView lights = encoder.mapBuffer(lightUniforms.currentBuffer(), false, true);
             GpuBuffer.MappedView quad = encoder.mapBuffer(quadUniforms.currentBuffer(), false, true);
             GpuBuffer.MappedView shadows = encoder.mapBuffer(shadowUniforms.currentBuffer(), false, true)) {
        //?} else {
        /*try (GpuBufferSlice.MappedView lights = lightUniforms.currentBuffer().map(false, true);
             GpuBufferSlice.MappedView quad = quadUniforms.currentBuffer().map(false, true);
             GpuBufferSlice.MappedView shadows = shadowUniforms.currentBuffer().map(false, true)) {
        *///?}
            int count = LightBlocks.writeLights(lights.data(), shadows.data(), volumes, frame.modelView(),
                frame.cameraPos(), taken, GameLight::texelOf, frame::standInShare, tiled);
            tiled.writeQuad(quad.data());
            return count;
        }
    }

    /**
     * Copies the colour target into the scene copy, remade at the target's size, since a pass cannot read what it
     * writes: every mode shapes its light by the scene as it was before any light, the default by the headroom each
     * surface had left, so the copy is taken once a frame lights are drawn, before the quad.
     */
    private void copyScene(GpuDevice device, CommandEncoder encoder, RenderTarget target) {
        GpuTexture colour = target.getColorTexture();
        if (sceneCopy == null || sceneCopy.getWidth(0) != colour.getWidth(0)
            || sceneCopy.getHeight(0) != colour.getHeight(0)) {
            closeSceneCopy();
            sceneCopy = device.createTexture(() -> "Luminel scene copy", SAMPLED_COPY_USAGE, colour.getFormat(),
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
