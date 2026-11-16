package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import dev.luminel.Luminel;
import dev.luminel.api.Light;
import dev.luminel.backend.Backend;
import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Frame;
import dev.luminel.lights.LightKind;
import dev.luminel.render.LightShaders.UniformBlock;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;

/**
 * Our own backend on 1.21.1: lights the opaque world from its depth buffer alone, in one pass after the opaque world is
 * drawn, as the 1.21.11 renderer does, drawing the lights with one quad over only the part of the screen they can reach
 * ({@link LightVolume}), each pixel of it trying the lights that reach round the camera and those its tile lists
 * ({@link TiledLights}), so that a pixel rebuilds its position and normal once however many lights crowd it and a
 * light costs the pixels of the tiles it reaches rather than the whole screen. Each pixel's position comes back from
 * its depth and the game's projection of the level (view bobbing included, as the depth was drawn with it), inverted in
 * the shader; a pixel beyond the reach of its lights is let go there, and the rest take their normal from the
 * positions of their neighbours and the lights in reach. In the default additive shaping the light is screen-blended:
 * each light, first taking on some of a coloured surface's own colour (found with the game's lightmap, which tells the
 * colour of the game's own light where the light hangs) and grown by the share of the headroom the surface had filled
 * (read from a copy of the scene taken before the quad), takes its share of the headroom up to white that the
 * scene and the other lights have left, so overlapping lights never push a surface past white, keep their gradients
 * where adding them would clip, and come out the same in any order (see {@link #drawQuad}). 1.21.1 predates the render
 * pipeline API, so the pass is plain OpenGL: a core shader of the game's ({@link LightShaders}), the uniform blocks in
 * GL uniform buffers bound by hand (1.21.1's uniforms know no blocks), and a framebuffer of its own holding only the
 * main target's colour texture, so that the main depth texture is read while drawing into a framebuffer it is not
 * attached to (reading the depth of the framebuffer being drawn into is undefined, and macOS's driver holds to that).
 * Nothing of the game's own terrain shaders is touched, so it draws the same under Sodium. Depth alone cannot tell that
 * a wall stands between a light and a surface, so each light that asks for shadows is dimmed by its visibility volume,
 * the share of it seen from each block round it, which {@link VisibilityVolumes} works out on the CPU from the grid of
 * blocks that stop light the client keeps; this renderer holds them in one GL texture with linear filtering, uploading
 * each volume as it is worked out, and the shader reads it once a light a pixel, as on the other trees. It draws the
 * shadows of Sable's ships too, which exist on this version alone: a light a ship may shadow has a second volume in
 * the same texture, worked out from the ship's blocks in its plot, and an entry in a fifth uniform buffer whose matrix
 * places that volume where the ship is drawn this frame, read once more a pixel and multiplied in.
 */
public final class DepthLightRenderer implements Backend {
    /** The depth the depth buffer is cleared to, where nothing was drawn: 1.21.1 draws depth the usual way round. */
    private static final float FAR_DEPTH = 1F;
    /** How the overworld shades a block's face facing down and facing up, taken while no level is loaded. */
    private static final float OVERWORLD_DOWN_SHADE = 0.5F;
    private static final float OVERWORLD_UP_SHADE = 1F;
    /** The vertices of the quad the lights are drawn with: two triangles. */
    private static final int QUAD_VERTICES = 6;
    /** Which of the textures the game hands its shaders is the lightmap: the third, its shaders' Sampler2. */
    private static final int LIGHTMAP_SHADER_TEXTURE = 2;

    private final ShapingSetting shaping;
    private final PassTimer timer = new PassTimer();
    /** The five blocks as written each frame, in the byte order the GPU reads. */
    private final ByteBuffer frameBlock = ByteBuffer.allocateDirect(LightBlocks.FRAME_BYTES)
        .order(ByteOrder.nativeOrder());
    private final ByteBuffer lightsBlock = ByteBuffer.allocateDirect(LightBlocks.LIGHTS_BYTES)
        .order(ByteOrder.nativeOrder());
    private final ByteBuffer quadBlock = ByteBuffer.allocateDirect(LightBlocks.QUAD_BYTES)
        .order(ByteOrder.nativeOrder());
    private final ByteBuffer shadowsBlock = ByteBuffer.allocateDirect(VisibilityVolumes.BLOCK_BYTES)
        .order(ByteOrder.nativeOrder());
    private final ByteBuffer shipShadowsBlock = ByteBuffer.allocateDirect(VisibilityVolumes.SHIP_BLOCK_BYTES)
        .order(ByteOrder.nativeOrder());
    /** The GL uniform buffers the blocks are uploaded to, made on the first frame drawn; 0 until then. */
    private int frameBuffer;
    private int lightsBuffer;
    private int quadBuffer;
    private int shadowsBuffer;
    private int shipShadowsBuffer;
    /** The lights' visibility volumes, worked out on the CPU. */
    private final VisibilityVolumes volumes = new VisibilityVolumes();
    /** The GL texture holding the volumes, made at the size they ask; 0 until first drawn. */
    private int volumeTexture;
    private int volumeWidth;
    private int volumeHeight;
    /** The frame's lights laid out for the one quad, and the GL texture its tiles list them in; 0 until first drawn. */
    private final TiledLights tiled = new TiledLights();
    private final ByteBuffer tileTexels = ByteBuffer.allocateDirect(TiledLights.BYTES);
    private int tileTexture;
    /**
     * The GL texture holding the game's light round the camera, a byte a block as {@link GameLightGrid} lays it out,
     * and the grid last uploaded into it, so that a grid made anew is uploaded whole; 0 and null until first drawn.
     */
    private int gameLightTexture;
    private GameLightGrid uploadedGameLight;
    /**
     * The game's light without the blocks lights stand in for, a second texture as the first, the grid last uploaded
     * into it, and the stand-ins the last frame was handed, for the report.
     */
    private int withoutTexture;
    private GameLightGrid uploadedWithout;
    private StandIns standIns;
    /** The vertex array the quad is drawn with, holding no vertices; 0 until first drawn. */
    private int noVertices;
    /** The framebuffer drawn into, holding only the main colour texture; 0 until first drawn. */
    private int lightTarget;
    /** The id of the colour texture the framebuffer last held, and whether it is complete with it. */
    private int attachedColour = -1;
    private boolean attachedComplete;
    /** The copy of the main colour every mode reads, made at the main target's size; 0 until first drawn. */
    private int sceneCopy;
    private int sceneWidth;
    private int sceneHeight;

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
    public boolean drawsShipShadows() {
        return true;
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
        Shaping mode = shaping.current();
        GameLightGrid without = mode.readsGameLight() && frame.standIns() != null ? frame.standIns().grid() : null;
        boolean standIn = without != null && LightShaders.standIn() != null;
        standIns = frame.standIns();
        ShaderInstance shader = standIn ? LightShaders.standIn() : LightShaders.of(mode);
        RenderTarget target = frame.target();
        if (shader == null || !target.useDepth || !attach(target) || !LightShaders.bindBlocks(shader)) {
            return;
        }
        List<? extends DrawnLight> taken = lights.subList(0, Math.min(lights.size(), LightBlocks.MAX_LIGHTS));
        volumes.frame(frame.occlusion(), frame.ships(), taken, frame.cameraPos());
        int count = upload(frame, taken);
        if (count == 0) {
            timer.forget();
            return;
        }
        uploadVolumes();
        uploadTiles();
        if (mode.readsGameLight()) {
            uploadGameLight(frame.gameLight());
        }
        if (standIn) {
            uploadWithout(without);
        }
        int bound = GlStateManager.getBoundFramebuffer();
        timer.begin();
        copyScene(target);
        shader.setSampler(LightShaders.SCENE_SAMPLER, sceneCopy);
        shader.setSampler(LightShaders.DEPTH_SAMPLER, target.getDepthTextureId());
        shader.setSampler(LightShaders.VOLUME_SAMPLER, volumeTexture);
        shader.setSampler(LightShaders.TILE_SAMPLER, tileTexture);
        if (mode.readsGameLight()) {
            shader.setSampler(LightShaders.LIGHTMAP_SAMPLER, lightmapTexture());
            shader.setSampler(LightShaders.GAME_LIGHT_SAMPLER, gameLightTexture);
        }
        if (standIn) {
            shader.setSampler(LightShaders.GAME_LIGHT_WITHOUT_SAMPLER, withoutTexture);
        }
        shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lightTarget);
        GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, UniformBlock.FRAME.binding(), frameBuffer);
        GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, UniformBlock.LIGHTS.binding(), lightsBuffer);
        GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, UniformBlock.QUAD.binding(), quadBuffer);
        GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, UniformBlock.SHADOWS.binding(), shadowsBuffer);
        GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, UniformBlock.SHIP_SHADOWS.binding(), shipShadowsBuffer);
        GlStateManager._glBindBuffer(GL31.GL_UNIFORM_BUFFER, 0);
        drawQuad(shader, mode, standIn);
        timer.end();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    /**
     * The GL texture of the game's lightmap, a texel for each block and sky light level, which the default shaping
     * reads to take the game's own light out of what a surface shows. The game keeps the texture to itself and hands
     * it to its shaders as their third texture, so it is turned on there as the game does before drawing the level,
     * which also binds it with the filtering the game gives it, through the game's own record of what GL has bound,
     * and read back; the shaders' third texture is then put back as it was.
     */
    private static int lightmapTexture() {
        int before = RenderSystem.getShaderTexture(LIGHTMAP_SHADER_TEXTURE);
        Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        int lightmap = RenderSystem.getShaderTexture(LIGHTMAP_SHADER_TEXTURE);
        RenderSystem.setShaderTexture(LIGHTMAP_SHADER_TEXTURE, before);
        return lightmap;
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
        return pass + "; " + volumes.report() + (uploadedGameLight == null ? "" : "; " + uploadedGameLight.report())
            + (standIns == null ? "" : "; " + standIns.report());
    }

    /**
     * Has the light framebuffer hold the main target's colour texture, and answers whether it is complete with it,
     * checked whenever the texture's id changes. The texture is attached again every frame: a resize deletes the
     * target's texture and makes a new one, which the driver may hand the same id, and a framebuffer not bound as a
     * texture is deleted goes on holding the deleted one, so the lights would be drawn where nothing shows them.
     */
    private boolean attach(RenderTarget target) {
        if (lightTarget == 0) {
            lightTarget = GlStateManager.glGenFramebuffers();
        }
        int colour = target.getColorTextureId();
        int bound = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lightTarget);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
            colour, 0);
        if (colour != attachedColour) {
            attachedColour = colour;
            attachedComplete = complete();
        }
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        return attachedComplete;
    }

    /** Whether the bound framebuffer is complete, saying so in the log when it is not. */
    private static boolean complete() {
        boolean complete = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
        if (!complete) {
            Luminel.LOGGER.error("The light framebuffer is incomplete with the main colour texture; the lights are not"
                + " drawn");
        }
        return complete;
    }

    /**
     * Writes the five blocks (OpenGL's depth is never zero-to-one), the lights and their shadows' entries for the
     * lights reaching anything in front of the camera, the quad they are drawn with and the ships' shadows' entries,
     * and uploads them; how many lights those are. Nothing is uploaded when there are none.
     */
    private int upload(Frame frame, List<? extends DrawnLight> taken) {
        if (frameBuffer == 0) {
            frameBuffer = GlStateManager._glGenBuffers();
            lightsBuffer = GlStateManager._glGenBuffers();
            quadBuffer = GlStateManager._glGenBuffers();
            shadowsBuffer = GlStateManager._glGenBuffers();
            shipShadowsBuffer = GlStateManager._glGenBuffers();
        }
        lightsBlock.clear();
        shadowsBlock.clear();
        int count = LightBlocks.writeLights(lightsBlock, shadowsBlock, volumes, frame.modelView(), frame.cameraPos(),
            taken, GameLight::texelOf, frame::standInShare, tiled);
        if (count == 0) {
            return 0;
        }
        frameBlock.clear();
        LightBlocks.writeFrame(frameBlock, frame.target().width, frame.target().height, count, false, FAR_DEPTH,
            frame.shadows(), frame.modelView(), frame.cameraPos(), faceShade(false), faceShade(true), tiled);
        tiled.writeQuad(quadBlock.clear());
        uploadBlock(UniformBlock.FRAME, frameBuffer, frameBlock);
        uploadBlock(UniformBlock.LIGHTS, lightsBuffer, lightsBlock);
        uploadBlock(UniformBlock.QUAD, quadBuffer, quadBlock);
        uploadBlock(UniformBlock.SHADOWS, shadowsBuffer, shadowsBlock);
        volumes.writeShipEntries(shipShadowsBlock.clear());
        uploadBlock(UniformBlock.SHIP_SHADOWS, shipShadowsBuffer, shipShadowsBlock);
        GlStateManager._glBindBuffer(GL31.GL_UNIFORM_BUFFER, 0);
        return count;
    }

    /**
     * Makes the volumes' texture at the size they ask, again as they grow, RGBA8 read with linear filtering so that one
     * read gives the eight blocks round a place, and uploads the volumes worked out or moved since the last frame. The
     * game leaves the pixel store as its last upload set it, so the rows are told to be packed one after another.
     */
    private void uploadVolumes() {
        if (volumeTexture == 0 || volumeWidth != volumes.textureWidth() || volumeHeight != volumes.textureHeight()) {
            if (volumeTexture != 0) {
                TextureUtil.releaseTextureId(volumeTexture);
            }
            volumeTexture = TextureUtil.generateTextureId();
            volumeWidth = volumes.textureWidth();
            volumeHeight = volumes.textureHeight();
            GlStateManager._bindTexture(volumeTexture);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, volumeWidth, volumeHeight, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, null);
            volumes.uploadAllAgain();
        }
        GlStateManager._bindTexture(volumeTexture);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, VisibilityVolume.TEXEL_BYTES);
        volumes.upload(DepthLightRenderer::writeRectangle);
        GlStateManager._bindTexture(0);
    }

    /**
     * Makes the game light's texture the first time, and uploads the sections of the game's light changed since the
     * last frame, or every section of a grid made anew.
     */
    private void uploadGameLight(GameLightGrid grid) {
        gameLightTexture = gridTexture(gameLightTexture);
        if (grid == null) {
            return;
        }
        if (grid != uploadedGameLight) {
            grid.uploadAllAgain();
            uploadedGameLight = grid;
        }
        writeGrid(gameLightTexture, grid);
    }

    /**
     * Makes the second texture the first time, and uploads the sections of the game's light without the blocks lights
     * stand in for changed since the last frame, or every section of a grid made anew.
     */
    private void uploadWithout(GameLightGrid grid) {
        withoutTexture = gridTexture(withoutTexture);
        if (grid != uploadedWithout) {
            grid.uploadAllAgain();
            uploadedWithout = grid;
        }
        writeGrid(withoutTexture, grid);
    }

    /** A texture for a grid of the game's light, RGBA8 read texel by texel: the one given, or made if there is none. */
    private static int gridTexture(int texture) {
        if (texture != 0) {
            return texture;
        }
        int made = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(made);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, GameLightGrid.TEXTURE_WIDTH,
            GameLightGrid.TEXTURE_HEIGHT, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, null);
        return made;
    }

    /** Uploads a grid's changed sections into its texture, the rows packed one after another. */
    private static void writeGrid(int texture, GameLightGrid grid) {
        GlStateManager._bindTexture(texture);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, GameLightGrid.TEXEL_BYTES);
        grid.upload(DepthLightRenderer::writeRectangle);
        GlStateManager._bindTexture(0);
    }

    /**
     * Writes the tiles' texture, made the first time at the size that holds every light listed in every tile, RGBA8
     * read texel by texel: the rows this frame's tiles and their lists take, packed one after another.
     */
    private void uploadTiles() {
        if (tileTexture == 0) {
            tileTexture = TextureUtil.generateTextureId();
            GlStateManager._bindTexture(tileTexture);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, TiledLights.WIDTH, TiledLights.HEIGHT, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, null);
        }
        int rows = tiled.writeTexture(tileTexels.clear());
        GlStateManager._bindTexture(tileTexture);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, TiledLights.TEXEL_BYTES);
        writeRectangle(0, 0, TiledLights.WIDTH, rows, tileTexels.flip());
        GlStateManager._bindTexture(0);
    }

    /**
     * Writes a rectangle of RGBA8 texels into the texture bound: a volume's, a section of the game's light, or the
     * tiles' rows.
     */
    private static void writeRectangle(int x, int y, int width, int height, ByteBuffer texels) {
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, texels);
    }

    /**
     * Uploads a block as written into its buffer, the buffer given the block's full size again each frame (so the
     * driver hands over fresh storage rather than wait for the last frame to finish reading) and filled only as far as
     * written.
     */
    private static void uploadBlock(UniformBlock block, int buffer, ByteBuffer written) {
        GlStateManager._glBindBuffer(GL31.GL_UNIFORM_BUFFER, buffer);
        GlStateManager._glBufferData(GL31.GL_UNIFORM_BUFFER, block.bytes(), GL15.GL_STREAM_DRAW);
        GL15.glBufferSubData(GL31.GL_UNIFORM_BUFFER, 0, written.flip());
    }

    /**
     * Copies the main colour into the scene copy, remade at the target's size, since a pass cannot read what it writes:
     * every mode shapes its light by the scene as it was before any light, the default by the headroom each surface had
     * left, so the copy is taken once a frame lights are drawn, before the quad.
     */
    private void copyScene(RenderTarget target) {
        if (sceneCopy == 0 || sceneWidth != target.width || sceneHeight != target.height) {
            if (sceneCopy != 0) {
                TextureUtil.releaseTextureId(sceneCopy);
            }
            sceneCopy = TextureUtil.generateTextureId();
            sceneWidth = target.width;
            sceneHeight = target.height;
            GlStateManager._bindTexture(sceneCopy);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, sceneWidth, sceneHeight, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, null);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
        GlStateManager._bindTexture(sceneCopy);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, sceneWidth, sceneHeight);
        GlStateManager._bindTexture(0);
    }

    /**
     * Draws the quad, six vertices the vertex shader places from their numbers alone; blended into the colour without
     * depth and without touching alpha, the state set back to the game's defaults afterwards. In the additive mode
     * the lights are screened into one another in the shader, and the quad blended ONE, ONE_MINUS_SRC_COLOR screens
     * them into what the scene left, so every light takes its share of the headroom up to white, in any order; the
     * scene and hue modes add their light, as they do on the other trees. A frame with a light standing in for its
     * block's game light is drawn unblended, its shader writing the finished colour, as no blend can darken what it is
     * screened into.
     */
    private void drawQuad(ShaderInstance shader, Shaping mode, boolean standIn) {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(true, true, true, false);
        GlStateManager.DestFactor destination = mode == Shaping.ADDITIVE
            ? GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR : GlStateManager.DestFactor.ONE;
        if (standIn) {
            RenderSystem.disableBlend();
        } else {
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, destination);
        }
        shader.apply();
        if (noVertices == 0) {
            noVertices = GlStateManager._glGenVertexArrays();
        }
        GlStateManager._glBindVertexArray(noVertices);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, QUAD_VERTICES);
        VertexBuffer.unbind();
        shader.clear();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /**
     * How the dimension shades a block's face facing up or down, as the game shades the level's blocks, which the
     * shader takes out of what a surface shows with the game's light.
     */
    private static float faceShade(boolean up) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return up ? OVERWORLD_UP_SHADE : OVERWORLD_DOWN_SHADE;
        }
        return level.getShade(up ? Direction.UP : Direction.DOWN, true);
    }
}
