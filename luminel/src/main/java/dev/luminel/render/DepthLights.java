package dev.luminel.render;

import dev.luminel.api.Light;
import dev.luminel.backend.Backend;
import dev.luminel.backend.Capabilities;
import dev.luminel.backend.Frame;
import dev.luminel.backend.MaskState;
import dev.luminel.compat.Sable;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.LightKind;
import dev.luminel.lights.LightRegistry;
import dev.luminel.lights.RecentCost;
import dev.luminel.render.ShaderContract.Block;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.Vec3;

/**
 * Our own backend, the same on every version: lights the world from its depth buffer alone, in one pass over the part
 * of the screen the lights reach ({@link TiledLights}), each light taking on the surface's own color by the game's
 * light on it ({@link GameLightGrid}) and dimmed where solid blocks hide it ({@link VisibilityVolumes}); where the
 * game draws translucent geometry afterwards, a second pass lights what that brought nearer. The GPU calls are the
 * version's ({@link DepthGpu}).
 */
public final class DepthLights implements Backend {
    /** The backend's id, as the status names it. */
    public static final String ID = "depth";
    /** How the overworld shades a block's face facing down and facing up, taken while no level is loaded. */
    private static final float OVERWORLD_DOWN_SHADE = 0.5F;
    private static final float OVERWORLD_UP_SHADE = 1F;
    /** What {@link #standInTakenOver} gives for a light not placed standing in. */
    private static final float NOT_STANDING_IN = -1F;
    /** How long the renderer goes unlit before it frees its copies of the main target, in nanoseconds. */
    private static final long COPIES_KEPT_NANOS = 5_000_000_000L;
    /** How many tiles' textures the frames write in turn: as many as frames the GPU may have in hand at once. */
    private static final int TILE_TEXTURES = 3;
    /**
     * The tiles' textures' rows as first made: the most the tiles and their cells take, and room for a table of 4096
     * slots of the blocks lights standing in lie in ({@link OwnBlocks}), made anew for a larger one.
     */
    private static final int TILE_ROWS = TiledLights.MOST_ROWS + 16;
    private final DepthGpu gpu;
    /**
     * What handing each lit frame to the GPU cost the processor: the uploads, the copies and the passes' calls, where a
     * driver that makes the CPU wait for the GPU shows.
     */
    private final RecentCost drawCost = new RecentCost();
    /** What each frame's draw cost the render thread in all, the grids, volumes and stand-ins among it. */
    private final RecentCost frameCost = new RecentCost();
    /** The frames lit by each shader, which each reader reads through a window of its own. */
    private final ShadingCounts shadings = new ShadingCounts();
    /** When the copies of the main target, a frame's size each, are freed: a few seconds after the last lit frame. */
    private final FreedWhenIdle copies = new FreedWhenIdle(COPIES_KEPT_NANOS);
    /** The spot lights' beams in the air. */
    private final Haze haze;
    /** The registry whose lights are drawn, for the blocks they stand in for. */
    private final LightRegistry registry;
    /** Sable's ships: those near the camera this frame, nearest first, and whether any lies within a box. */
    private final Sable sable;
    private final Reloads reloads = new Reloads();
    /** The means of the blocks' sprites, which the surfaces' colors and glass's tints both take. */
    private final SpriteMeans sprites = new SpriteMeans(reloads);
    /** The blocks round the camera that stop light, and aboard ships, kept while lights with shadows are drawn. */
    private final LevelOcclusion occlusion = new LevelOcclusion(sprites);
    /** The ship that may shadow each of the frame's lights, named afresh each frame. */
    private final ShipShadows shipShadows = new ShipShadows(occlusion.ships());
    /** The game's own light round the camera, and that without the blocks lights stand in for. */
    private final LevelGameLight gameLight = new LevelGameLight();
    /** The own colors of the blocks round the camera. */
    private final LevelSurfaces surfaces = new LevelSurfaces(sprites);
    private final VisibilityVolumes volumes = new VisibilityVolumes();
    /** The frame's lights laid out for the one quad, and what writes the blocks. */
    private final TiledLights tiled = new TiledLights();
    /** The images lights shine through, each in its slot of the masks' texture. */
    private final MaskImages maskImages = new MaskImages(reloads);
    private final LightBlocks blocks = new LightBlocks(maskImages);
    /** Where each light standing in is drawn: where set, or where it was while the terrain lacks its blocks' change. */
    private final HeldEnds heldEnds = new HeldEnds();
    /** The blocks the frame's lights standing in lie in, for the shader to tell a light's own block by. */
    private final OwnBlocks ownBlocks = new OwnBlocks();
    /** What the screen shows this frame, for leaving out the lights past its sides and laying the tiles over it. */
    private final ScreenBounds screen = new ScreenBounds();
    /** How many lights the frame last lit was handed and how many of them it wrote, for the status. */
    private int lastHanded;
    private int lastWritten;
    /** The blocks as written each frame, in the byte order the GPU reads, and the tiles' texels. */
    private final ByteBuffer frameBlock = block(Block.FRAME);
    private final ByteBuffer lightsBlock = block(Block.LIGHTS);
    private final ByteBuffer quadBlock = block(Block.QUAD);
    private final ByteBuffer shadowsBlock = block(Block.SHADOWS);
    private final ByteBuffer shipShadowsBlock = block(Block.SHIP_SHADOWS);
    private ByteBuffer tileTexels = tileTexels(TILE_ROWS);
    /** What each block was last written with, so an unchanged one is not written again. */
    private final Map<Block, WrittenBytes> blocksWritten = new EnumMap<>(Block.class);
    private final QuadOrder quadOrder = new QuadOrder();
    /** Mods' quads drawn a hair nearer than they lie, so one exactly on a face wins against it. */
    private final QuadDepthPull quadPull = new QuadDepthPull();
    /** Whether mods' quads are pulled toward the camera so; the play tests hold it off. */
    private boolean quadPullOn = true;
    private final QuadTextures quadTextures = new QuadTextures();
    /** Whether the game's particle shaders are its own, which Luminel's takes the place of. */
    private final ParticleShaders particleShaders = new ParticleShaders();
    /** The volumes' texture, made at the size they ask; null until first drawn, as the other textures are. */
    private DepthGpu.Texture volumeTexture;
    private int volumeWidth;
    private int volumeHeight;
    /**
     * The tiles' textures, three in turn as the uniform blocks are, so a frame never writes the one an earlier frame's
     * pass may still read; the one written last, which the pass reads, null for none; and the texels written into it.
     */
    private final FrameRing<DepthGpu.Texture> tileTextures = new FrameRing<>(TILE_TEXTURES);
    private DepthGpu.Texture tileTexture;
    private final WrittenBytes tilesWritten = new WrittenBytes();
    /** The tiles' textures' rows: the tiles' and cells' most, then as many as the own blocks' table has taken. */
    private int tileRows = TILE_ROWS;
    /** The two grids' textures, and the grid last uploaded into each, so that a grid made anew is uploaded whole. */
    private DepthGpu.Texture gameLightTexture;
    private GameLightGrid uploadedGameLight;
    private DepthGpu.Texture withoutTexture;
    /** The stand-ins last mirrored into that texture, which a new one fills afresh. */
    private StandIns mirroredInto;
    /** The surface grid's texture and its palette's, and the grid last uploaded. */
    private DepthGpu.Texture surfaceTexture;
    private DepthGpu.Texture paletteTexture;
    /** The masks' texture, made as the first image is up. */
    private DepthGpu.Texture maskTexture;
    /** How the programs drawing masks fared in the last frame that wanted them. */
    private MaskState maskPrograms = MaskState.LOADING;
    /** Whether that frame was drawn by the form it wanted, and not by the one that can meanwhile. */
    private boolean maskFormDrawn;
    /** Whether the play tests have them draw every frame. */
    private boolean masksAlways;
    private GameLightGrid uploadedSurfaces;
    /** Whether the surface grid's texture may hold a grid no longer kept, to be blanked before it is read. */
    private boolean surfacesStale;
    /** The game's light without stand-in blocks this frame is drawn with, or null while no light stands in. */
    private StandIns standIns;
    /** Whether the frame last drawn could have lights stand in: it draws, and no shader pack draws the world. */
    private boolean standInsDrawn;
    /** Whether the game's own renderer draws the terrain, so the version may read which sections hold what. */
    private final boolean gameDrawsTerrain;
    /** Whether the second pass is left out of a frame with nothing it lights in reach; the play tests hold it off. */
    private boolean translucentSkip = true;
    /** What became of the second pass of the frame last lit, for the status. */
    private SecondPass secondPass = SecondPass.NONE;
    /** The lights of the frame whose second pass is to come, for whether anything it lights lies within reach. */
    private Reaches translucentReaches;
    private final Reaches reaches = new Reaches();
    /** Whether ships' blocks stop light where the version's shader reads them; the play tests hold it off. */
    private boolean shipShadowsOn = true;
    /** Whether the lights are fogged as the game fogged the surfaces they light; the play tests hold it off. */
    private boolean gameFogOn = true;
    /** Whether translucent geometry is lit by a second pass where the version has one: the setting, or a command's. */
    private boolean translucentsOn = true;
    /** Whether spot lights' beams are drawn in the air: the player's setting, or a command's. */
    private boolean beamsOn = true;
    /** Whether this frame's beams were drawn before what the game draws on top of everything. */
    private boolean beamsDone;
    /** Whether the pass leaves pixels a mod marked full-bright as drawn: the setting, or a command's. */
    private boolean fullBrightOn = true;
    /** The frame whose second pass is to come, from the first until it is drawn, and what it reads; null for none. */
    private Frame translucentFrame;
    private DepthGpu.Pass translucentPass;
    /** Whether the depth has been copied for that pass. */
    private boolean depthCopied;
    /** Whether surfaces' colors come from the surface grid too; the play tests hold it off. */
    private boolean surfaceGridOn = true;
    /** Whether a surface within the depth's noise of an axis takes it for its normal; the play tests hold it off. */
    private boolean faceNormalsOn = true;
    /** Whether the pass reads the depth as coarse as a 24-bit buffer's at 3840 by 2054; the play tests turn it on. */
    private boolean coarseDepth;
    /** Whether the sky's light yields to the lights; the play tests keep it whole, on the same path (SKY_KEPT). */
    private boolean moonYieldOn = true;
    /**
     * Whether the sky's light yields to this frame's lights, drawn by the sky path or the stand-in shader: where lights
     * may stand in and the game light's texture holds sky light anywhere in the window round the camera.
     */
    private boolean moonYields;
    /** Whether a frame the sky path would draw is drawn by it; the play tests hold it to the stand-in shader. */
    private boolean skyPathOn = true;
    /** Whether a light standing in aboard a ship lights the world round it as its blocks would; a check's control. */
    private boolean shipStandInsOn = true;
    /** Whether a pixel tries only the lights its depth's bin holds of those its tile lists, as players have it. */
    private boolean depthBinsOn = true;
    /** Whether neighbors in the game light's grids sharing a texel share its read; the play tests read every one. */
    private boolean texelsShared = true;
    /** Whether a pixel on a light's own block skips the lights standing in; the play tests shade it with them. */
    private boolean ownSkipOn = true;
    /** How a stand-in frame works a pixel's surface out: as players have it, or as a play test holds it. */
    private SurfaceWork surfaceWork = SurfaceWork.ONCE;
    /** The shader the frame last lit was drawn by, null before any, and whether it drew split, for the status. */
    private DepthGpu.Shading lastShading;
    private boolean lastSplit;
    /** A skipped main pass cannot make a light visible, even with its shadow volume ready. */
    private boolean missingPass;
    /** How many frames the pass was drawn in, for the play tests' watch. */
    private long litFrames;
    /** Which pixels the passes shade; the play tests hold it. */
    private LightDetail lightDetail = LightDetail.AUTO;
    /** How far apart the frame last drawn shaded its first pass's pixels, 1 for every one; 0 for one it lit none of. */
    private int drawnSpacing;
    /** Whether the second pass shades only the pixels the first does; the play tests hold it at every one. */
    private boolean translucentHalfOn = true;
    /** Whether the frame last drawn lit its second pass so; false for one it lit none of. */
    private boolean drewTranslucentHalf;
    /** Whether the game's particles take the lights; the play tests hold it off. */
    private boolean particlesOn = true;
    /** Whether the first-person hand takes the lights; the play tests hold it off. */
    private boolean handOn = true;
    /** The camera the blocks the particles read were written for, while they take the lights; else null. */
    private Vec3 particleCamera;
    /** How many batches of particles Luminel's particle shader drew in the frame before, for the status. */
    private int particleBatches;
    /** How often the game took the hand's lightmap in place of its own in the frame before, for the status. */
    private int handSwaps;
    /** Whether this frame and the one before drew the hand's lightmap, a light reaching round the camera. */
    private boolean handLightmapDrawn;
    private boolean handLightmapDrawnBefore;

    /**
     * Draws the lights of {@code registry} through {@code gpu} beside {@code sable}'s ships; {@code gameDrawsTerrain}
     * says no other mod draws the terrain in the game's place.
     */
    public DepthLights(DepthGpu gpu, LightRegistry registry, Sable sable, boolean gameDrawsTerrain) {
        loadDrawClasses();
        this.gpu = gpu;
        haze = new Haze(gpu.haze(), reloads::count, volumes::reachesGlass, volumes::lacksRoom);
        this.registry = registry;
        this.sable = sable;
        this.gameDrawsTerrain = gameDrawsTerrain;
    }

    /**
     * Load the classes first needed together on a lit frame, including their nested types. Defining them through
     * the mod loader can cost a frame. Class literals and nest lookup leave static initialization until use.
     */
    private static void loadDrawClasses() {
        for (Class<?> type : List.of(SectionSlots.class, SectionWindow.class, BlockSurfaces.class, Occluders.class,
            LightRules.class, GameLightGrid.class, GridBlanks.class, TerrainShown.class, SurfaceColors.class,
            FaceColors.class, StandIns.class, LightWithout.class, StandInBoxes.class, DeviceFacts.class, GpuFacts.class,
            VisibilityVolumes.class, ShipPlace.class, VisibilityVolume.class, OccupancyCopy.class,
            DepthLightRenderer.class, HeldEnds.class, GameLight.class, VisibilityAtlas.class, OwnBlocks.class,
            DepthGpu.class, PassTiming.class, GlPassTimer.class, TextureBarrier.class, Reaches.class)) {
            type.getNestMembers();
        }
        DepthLightRenderer.loadDrawClasses();
    }

    private static ByteBuffer block(Block block) {
        return ByteBuffer.allocateDirect(block.bytes()).order(ByteOrder.nativeOrder());
    }

    @Override
    public String id() {
        return ID;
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
    public Capabilities capabilities() {
        Capabilities others = Capabilities.PLAIN.andShadows().andShipShadows(gpu.shipShadows()).andStandIns()
            .andOntoPicture().andKeepsFullBright(fullBrightOn);
        return gpu.maskedPrograms().refused() ? others : others.andSpotMasks();
    }

    /** A light with shadows waiting for its first visibility volume shows nothing yet. */
    @Override
    public boolean showed(DrawnLight light) {
        return !missingPass && !volumes.waiting(light);
    }

    @Override
    public MaskState maskState(DrawnLight light) {
        MaskState image = maskImages.state(light);
        return image == MaskState.SHOWN ? maskPrograms : image;
    }

    /** Whether it leaves a light's beam in the air out, as the light's shadows find no room. */
    public boolean leavesBeamOut(DrawnLight light) {
        return light.haze() > 0 && volumes.lacksRoom(light);
    }

    /**
     * Keeps the grids for the frame, then writes the blocks and textures the pass reads and draws it: nothing for a
     * frame without lights, or with none reaching anything in front of the camera.
     */
    @Override
    public void draw(Frame frame, List<? extends DrawnLight> lights) {
        long started = System.nanoTime();
        drawLit(frame, lights);
        frameCost.add(System.nanoTime() - started);
    }

    private void drawLit(Frame frame, List<? extends DrawnLight> lights) {
        ClientLevel level = Minecraft.getInstance().level;
        Vec3 camera = frame.cameraPos();
        translucentFrame = null;
        haze.forget();
        drawnSpacing = 0;
        drewTranslucentHalf = false;
        boolean markedParticles = gpu.markedParticlesDrawn();
        gpu.lightParticles(null);
        gpu.lightHand(null);
        particleCamera = null;
        OcclusionGrid grid = occlusion(frame, lights, level);
        long readFrom = System.nanoTime();
        GameLightGrid lightGrid = gameLight.frame(!lights.isEmpty(), level, camera,
            LevelGameLight.READ_BUDGET_NANOS / (surfaces.caughtUp() ? 1 : 2));
        GameLightGrid surfaceGrid = surfaces.frame(!lights.isEmpty() && surfaceGridOn, level, camera,
            LevelGameLight.READ_BUDGET_NANOS - (System.nanoTime() - readFrom));
        standInsDrawn = !frame.shaderPack();
        standIns = gameLight.standIns(lightGrid != null && standInsDrawn, registry.standInBlocks(),
            registry.standInBoxes(), registry.standInVersion(), camera);
        if (uploadedGameLight != gameLight.kept()) {
            uploadedGameLight = null;
        }
        if (uploadedSurfaces != null && uploadedSurfaces != surfaces.kept()) {
            uploadedSurfaces = null;
            surfacesStale = true;
        }
        if (mirroredInto != gameLight.standIns()) {
            mirroredInto = null;
        }
        if (lights.isEmpty()) {
            volumes.idle();
            forgetDrawn();
            forgetTimes();
            return;
        }
        if (!gpu.ready(frame)) {
            return;
        }
        List<? extends DrawnLight> taken = lights.subList(0, Math.min(lights.size(), LightBlocks.MAX_LIGHTS));
        volumes.frame(grid, occlusion.far(), gpu.shipShadows() ? shipShadows : null, taken, camera);
        uploadGameLight(lightGrid);
        heldEnds.frame(taken, standIns == null ? block -> true : standIns::showsLightOf);
        moonYields = standInsDrawn && lightGrid != null && lightGrid.showsSky();
        screen.take(gpu.levelProjection());
        maskImages.frame(this::maskTexture);
        LightBlocks.Sources aboard = shipStandInsOn ? GameLight::aboardSource : LightBlocks.Sources.NONE;
        int count = blocks.writeLights(lightsBlock.clear(), shadowsBlock.clear(), volumes, frame.modelView(), camera,
            taken, heldEnds, GameLight::texelOf, this::standInTakenOver, aboard, tiled, screen);
        lastHanded = taken.size();
        lastWritten = count;
        if (count == 0) {
            forgetTimes();
            return;
        }
        long drawFrom = System.nanoTime();
        copies.lit(drawFrom);
        maskImages.written();
        boolean alike = surfaceWork == SurfaceWork.WHOLE || surfaceWork == SurfaceWork.ONCE && blocks.surfacesAlike();
        boolean split = surfaceWork == SurfaceWork.ONCE && !alike && blocks.surfacesAlikeNear();
        DepthGpu.Texture without = withoutFor(taken);
        DepthGpu.Shading shading = without != null ? standInShading(taken, alike)
            : moonYields ? DepthGpu.Shading.SKY_YIELD : DepthGpu.Shading.PLAIN;
        // Only for a shader standing lights in: the half composite lets go own-block pixels a fallback's fill lights.
        if (gpu.drawnBy(shading).standsIn()) {
            ownBlocks.frame(drawnAt -> blocks.forEachWritten(taken, drawnAt), camera.x, camera.y, camera.z);
        } else {
            ownBlocks.none();
        }
        int spacing = lightDetail.spacing(frame.target().width, frame.target().height);
        DepthGpu.Masked masked = maskedForm(shading, spacing);
        if (masked != null) {
            // None of these programs draws a frame split by distance.
            split = false;
            spacing = masked.half() ? spacing : 1;
        }
        writeBlocks(frame, count, markedParticles, split, spacing);
        uploadVolumes();
        uploadTiles(tiled, ownBlocks);
        uploadSurfaces(surfaceGrid);
        DepthGpu.Pass pass = new DepthGpu.Pass(volumeTexture, tileTexture, gameLightTexture, without, surfaceTexture,
            paletteTexture, maskTexture, masked, volumes.read(), shading, without != null && split, spacing,
            ownBlocks.composite(ownSkipOn));
        gpu.clock().begin();
        gpu.readyScene(frame);
        DepthGpu.Drawn drawn = gpu.draw(frame, pass);
        if (!notePass(shading, drawn, spacing)) {
            gpu.clock().end();
            forgetTimes();
            return;
        }
        awaitTranslucents(frame, taken);
        gpu.clock().end();
        if (lightsParticles() && !frame.shaderPack()) {
            gpu.lightParticles(pass);
            particleCamera = camera;
        }
        if (lightsHand() && !frame.shaderPack() && tiled.roundCamera() > 0) {
            handLightmapDrawn = gpu.lightHand(pass);
        }
        if (beamsOn) {
            haze.lit(frame, pass, blocks, taken, count, tiled.roundCamera(),
                new HazeBlock.Screen(frame.target().width, frame.target().height, gpu.depthZeroToOne()));
        }
        if (!gpu.copiesDepthBeforeTranslucents()) {
            beamsSeenThrough();
        }
        drawCost.add(System.nanoTime() - drawFrom);
    }

    /** A missing pipeline must not count as a frame lit or leave the previous frame visible to the registry. */
    boolean notePass(DepthGpu.Shading shading, DepthGpu.Drawn drawn, int spacing) {
        missingPass = drawn == null;
        if (missingPass) {
            secondPass = SecondPass.NONE;
            lastShading = null;
            return false;
        }
        lastShading = shading;
        litFrames++;
        drawnSpacing = drawn.half() ? spacing : 1;
        lastSplit = drawn.split();
        shadings.count(shading, drawn.half(), lastSplit);
        return true;
    }

    /**
     * Forgets the passes' times and the draw's, while nothing is drawn, so none is reported of a pass that stopped; and
     * frees the copies of the main target once nothing has been drawn for a few seconds.
     */
    private void forgetTimes() {
        forgetPassTimes();
        drawCost.clear();
        if (copies.freeNow(System.nanoTime())) {
            gpu.releaseCopies();
        }
    }

    /**
     * Before a frame's level is drawn from that camera: the particles drawn before its lights take the frame before's,
     * from where they were drawn, and none under a shader pack; the hand takes only this frame's.
     */
    public void beforeLevel(Vec3 camera, boolean shaderPack) {
        particleBatches = gpu.particleBatchesSwapped();
        handSwaps = gpu.handLightmapSwaps();
        handLightmapDrawnBefore = handLightmapDrawn;
        handLightmapDrawn = false;
        gpu.lightHand(null);
        if (shaderPack) {
            gpu.lightParticles(null);
            particleCamera = null;
        } else if (particleCamera != null) {
            gpu.particlesSeenFrom(camera.x - particleCamera.x, camera.y - particleCamera.y,
                camera.z - particleCamera.z);
        }
    }

    /**
     * Readies the frame's second pass over its lights, if it has one, shading the pixels the first pass did, copying
     * the depth now unless the version copies it later; where it copies it now, lets the pass go here if nothing it
     * would light may be drawn within reach before it.
     */
    private void awaitTranslucents(Frame frame, List<? extends DrawnLight> lights) {
        secondPass = SecondPass.NONE;
        if (!translucentsDrawn(frame)) {
            gpu.translucentClock().forget();
            return;
        }
        translucentReaches = gameDrawsTerrain && translucentSkip ? reaches.take(lights, heldEnds) : null;
        depthCopied = !gpu.copiesDepthBeforeTranslucents();
        if (depthCopied && !translucentsWithinReach()) {
            leaveOutTranslucents();
            return;
        }
        translucentFrame = frame;
        int spacing = translucentHalfOn ? drawnSpacing : 1;
        DepthGpu.Masked masked = maskedForm(null, spacing);
        // The composite step is the first pass's alone; nothing reads it here.
        translucentPass = new DepthGpu.Pass(volumeTexture, tileTexture, gameLightTexture, null, surfaceTexture,
            paletteTexture, maskTexture, masked, volumes.read(), DepthGpu.Shading.PLAIN, false,
            masked == null || masked.half() ? spacing : 1, DepthGpu.HalfStep.COMPOSITE);
        if (depthCopied) {
            gpu.copyDepth(frame);
        }
    }

    /** Leaves the frame's second pass and the depth's copy out, as nothing it would light lies within reach. */
    private void leaveOutTranslucents() {
        translucentFrame = null;
        secondPass = SecondPass.LEFT_OUT;
        gpu.translucentClock().forget();
    }

    /** Whether a second pass lights the frame's translucent geometry: never under a shader pack. */
    private boolean translucentsDrawn(Frame frame) {
        return translucentsOn && !frame.shaderPack() && gpu.translucentsFollow();
    }

    @Override
    public void beforeTranslucents() {
        copyBeforeTranslucents();
        if (gpu.copiesDepthBeforeTranslucents()) {
            beamsSeenThrough();
        }
    }

    /**
     * Has the frame's beams seen through water and glass where the game is about to draw any in view, and through all
     * that is clear where the picture tells how clear it is: by the depth before them, the second pass's copy or, where
     * it takes none, one of their own.
     */
    private void beamsSeenThrough() {
        Frame frame = haze.waiting();
        if (frame == null) {
            return;
        }
        boolean told = haze.emptyAlpha();
        if (told || gpu.translucentTerrainInView()) {
            haze.seeThrough();
            if (!gpu.translucentsComposited() && !awaitsTranslucents() && gpu.ready(frame)) {
                gpu.copyDepth(frame);
            }
        }
    }

    /** Copies the depth for the second pass, or lets the pass go where nothing it would light lies within reach. */
    private void copyBeforeTranslucents() {
        if (translucentFrame != null && !depthCopied && gpu.ready(translucentFrame)) {
            if (!translucentsWithinReach()) {
                leaveOutTranslucents();
                gpu.flush();
                return;
            }
            long copyFrom = System.nanoTime();
            gpu.copyDepth(translucentFrame);
            drawCost.addToLast(System.nanoTime() - copyFrom);
            depthCopied = true;
        }
    }

    /**
     * Whether anything the second pass would light may be drawn within the lights' reach before it: as the version
     * reads it from what the game draws there, but always under another mod's terrain renderer or where a ship may
     * lie, whose blocks Sable draws with the terrain.
     */
    private boolean translucentsWithinReach() {
        if (translucentReaches == null) {
            return true;
        }
        double[] box = translucentReaches.all();
        return sable.mayMeet(box[0], box[1], box[2], box[3], box[4], box[5])
            || gpu.translucentsNear(translucentReaches);
    }

    @Override
    public boolean awaitsTranslucents() {
        return translucentFrame != null && depthCopied;
    }

    /** The second pass, over what was drawn nearer since the depth's copy; none where the first drew nothing. */
    @Override
    public void drawTranslucents() {
        if (haze.seesThrough() && gpu.translucentsComposited()) {
            gpu.keepTranslucentDepth(haze.waiting());
        }
        Frame frame = translucentFrame;
        translucentFrame = null;
        if (frame != null && depthCopied && gpu.ready(frame)) {
            long drawFrom = System.nanoTime();
            gpu.translucentClock().begin();
            DepthGpu.Resolution drawn = gpu.drawTranslucents(frame, translucentPass);
            gpu.translucentClock().end();
            drewTranslucentHalf = drawn == DepthGpu.Resolution.HALF;
            secondPass = drawn == DepthGpu.Resolution.NONE ? SecondPass.NONE : SecondPass.DRAWN;
            drawCost.addToLast(System.nanoTime() - drawFrom);
        }
    }

    @Override
    public boolean drawsInAir() {
        return beamsOn && haze.asked();
    }

    @Override
    public void beforeOnTop() {
        drawBeams();
        beamsDone = true;
    }

    @Override
    public void afterLevel() {
        if (!beamsDone) {
            drawBeams();
        }
        beamsDone = false;
    }

    private void drawBeams() {
        if (haze.waiting() != null) {
            gpu.write(ShaderContract.Block.HAZE, haze.block());
        }
        haze.draw();
    }

    /**
     * The second game light texture for a frame's lights, which has the stand-in shader draw them: null with no light
     * drawn placed standing in, the frame then drawn plainly or by the sky path, and the first until the stand-ins hand
     * theirs over, so such a light leaves its own block's faces alone from its first frame; the first too for a frame
     * the sky path would draw while the play tests hold it to the stand-in shader.
     */
    private DepthGpu.Texture withoutFor(List<? extends DrawnLight> lights) {
        if (standInsDrawn && lights.stream().anyMatch(DrawnLight::placedStandingIn)) {
            return standIns != null && standIns.handed(uploadedGameLight) ? withoutTexture : gameLightTexture;
        }
        return moonYields && !skyPathOn ? gameLightTexture : null;
    }

    /**
     * Back to front, then pulled toward the camera (QuadDepthPull), in runs sharing a texture, fogged as the lights
     * are: by the game's fog, unless a shader pack draws the world.
     */
    @Override
    public void drawQuads(Frame frame, ByteBuffer corners, List<String> textures, boolean overlay) {
        if (gpu.ready(frame)) {
            QuadOrder.Ordered ordered = quadOrder.backToFront(corners, textures);
            gpu.drawQuads(frame, quadPullOn ? quadPull.pulled(ordered.corners(), textures.size()) : ordered.corners(),
                quadTextures.runs(ordered.textures()), gameFogOn && !frame.shaderPack(), overlay);
        }
    }

    @Override
    public void keepOverlayDepth(Frame frame) {
        if (gpu.ready(frame)) {
            gpu.keepTranslucentDepth(frame);
        }
    }

    /** After the translucent geometry wherever the version hands that moment over; a shader pack's frame has none. */
    @Override
    public OverlayMoment overlayMoment(Frame frame) {
        if (frame.shaderPack() || !gpu.translucentsFollow()) {
            return OverlayMoment.WITH_QUADS;
        }
        return gpu.translucentsComposited() ? OverlayMoment.AFTER_LEVEL : OverlayMoment.AFTER_TRANSLUCENTS;
    }

    /**
     * The blocks round the camera that stop light, for a frame with shadows, or null: kept and read each frame, with
     * the grids of the ships that may shadow the frame's lights where the version draws ships' shadows.
     */
    private OcclusionGrid occlusion(Frame frame, List<? extends DrawnLight> lights, ClientLevel level) {
        if (frame.shadows() && shipShadowsOn && gpu.shipShadows()) {
            shipShadows.frame(sable.near(), lights, frame.cameraPos());
        } else {
            shipShadows.clear();
        }
        return occlusion.frame(frame.shadows(), shipShadows.ships(), lights, level, frame.cameraPos());
    }

    /**
     * How far a light has taken its blocks' game light over ({@link StandIns#takenOver}), from 0 to 1, which the shader
     * times its fade; {@link LightBlocks#KEPT_WHOLE} for one taken over whole whose blocks are going out
     * ({@link StandIns#goingOut}); negative for a light not placed standing in. One aboard a ship has taken its blocks'
     * over whole, as the world never showed their light.
     */
    private float standInTakenOver(DrawnLight light) {
        if (!light.placedStandingIn()) {
            return NOT_STANDING_IN;
        }
        if (light.aboardBlocks().length > 0) {
            return 1F;
        }
        long[] blocks = light.standInBlocks();
        if (blocks.length == 0 || standIns == null || !standIns.handed(uploadedGameLight)) {
            return 0F;
        }
        float takenOver = standIns.takenOver(blocks);
        return takenOver >= 1F && standIns.goingOut(blocks) ? LightBlocks.KEPT_WHOLE : takenOver;
    }

    /**
     * Writes the frame's block and the quad's, and hands the GPU every block that changed, the lights' as written
     * already; the pass leaves particles marked as lit alone only where {@code markedParticles} says any were drawn,
     * and is split by distance where {@code split} says.
     */
    private void writeBlocks(Frame frame, int count, boolean markedParticles, boolean split, int spacing) {
        int scene = (gameFogOn && !frame.shaderPack() ? LightBlocks.SCENE_FOGGED : 0)
            | (markedParticles ? LightBlocks.SCENE_MARKED : 0) | (faceNormalsOn ? 0 : LightBlocks.NORMALS_REBUILT)
            | (coarseDepth ? LightBlocks.DEPTH_COARSE : 0) | (moonYields ? LightBlocks.MOON_YIELD : 0)
            | (moonYieldOn ? 0 : LightBlocks.SKY_KEPT) | (texelsShared ? 0 : LightBlocks.EVERY_TEXEL)
            | (split ? LightBlocks.SURFACES_SPLIT : 0) | (honoursFullBright(frame) ? LightBlocks.SCENE_FULL_BRIGHT : 0)
            | (ownSkipOn ? 0 : LightBlocks.OWN_SHADED) | spacing << LightBlocks.SPACING_SHIFT | volumes.entryBits();
        blocks.writeFrame(frameBlock.clear(), frame.target().width, frame.target().height, count,
            gpu.depthZeroToOne(), gpu.farDepth(), frame.shadows(), scene, frame.modelView(), frame.cameraPos(),
            faceShade(false), faceShade(true), tiled, volumes, gpu.facts().planeSnap(), ownBlocks);
        tiled.writeQuad(quadBlock.clear());
        write(Block.FRAME, frameBlock.flip());
        write(Block.LIGHTS, lightsBlock.flip());
        write(Block.QUAD, quadBlock.flip());
        write(Block.SHADOWS, shadowsBlock.flip());
        if (gpu.shipShadows()) {
            volumes.writeShipEntries(shipShadowsBlock.clear());
            write(Block.SHIP_SHADOWS, shipShadowsBlock.flip());
        }
    }

    /** How the dimension shades a face facing up or down, which the shader takes out of what a surface shows. */
    private static float faceShade(boolean up) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return up ? OVERWORLD_UP_SHADE : OVERWORLD_DOWN_SHADE;
        }
        return LightRules.faceShade(level, up);
    }

    /** Makes the volumes' texture at the size they ask, again as they grow, and uploads the volumes changed. */
    private void uploadVolumes() {
        if (volumeTexture == null || volumeWidth != volumes.textureWidth()
            || volumeHeight != volumes.textureHeight()) {
            close(volumeTexture);
            volumeWidth = volumes.textureWidth();
            volumeHeight = volumes.textureHeight();
            volumeTexture = gpu.texture("Luminel visibility volumes", volumeWidth, volumeHeight, true);
            volumes.uploadAllAgain();
        }
        volumes.upload(volumeTexture::write);
    }

    /**
     * The form of the light shader drawing a pass's lights through their masks, the first by that shading, for
     * null the second; null where no light has one, or while no program draws them.
     */
    private DepthGpu.Masked maskedForm(DepthGpu.Shading shading, int spacing) {
        if (!blocks.anyMasked() && !masksAlways) {
            return null;
        }
        MaskedPrograms<?> programs = gpu.maskedPrograms();
        DepthGpu.Masked wanted = new DepthGpu.Masked(shading, spacing > 1 && !gpu.halfRefused());
        DepthGpu.Masked drawn = programs.drawn(wanted);
        if (shading != null) {
            maskPrograms = drawn != null ? MaskState.SHOWN
                : programs.refused(wanted) ? MaskState.BROKEN : MaskState.LOADING;
            maskFormDrawn = wanted.equals(drawn);
        }
        return drawn;
    }

    private DepthGpu.Texture maskTexture() {
        if (maskTexture == null) {
            maskTexture = gpu.mippedTexture("Luminel masks", MaskImages.TEXTURE_SIDE, MaskImages.TEXTURE_SIDE,
                MaskLevels.COUNT);
        }
        return maskTexture;
    }

    /** Hands the GPU a block, unless it holds the same already. */
    void write(Block block, ByteBuffer bytes) {
        if (blocksWritten.computeIfAbsent(block, unwritten -> new WrittenBytes()).changes(bytes)) {
            gpu.write(block, bytes);
        }
    }

    /**
     * Writes the rows this frame's {@code tiles} and their cells take, and its {@code table} after them, into the next
     * of the tiles' textures; none where they are as last written. Both must be the frame's: the shader finds the table
     * at the row the frame's block names. The textures are made anew when the table outgrows them, with rows for it and
     * the most the tiles take.
     */
    void uploadTiles(TiledLights tiles, OwnBlocks table) {
        if (tiles.rows() + table.rows() > tileRows) {
            tileTextures.clear(DepthLights::close);
            tileTexture = null;
            tilesWritten.forget();
            tileRows = TiledLights.MOST_ROWS + table.rows();
            tileTexels = tileTexels(tileRows);
        }
        tileTexels.clear();
        int written = tiles.writeTexture(tileTexels) + table.writeTexture(tileTexels);
        if (!tilesWritten.changes(tileTexels.flip())) {
            return;
        }
        tileTexture = tileTextures.next(() -> gpu.texture("Luminel light tiles", TiledLights.WIDTH, tileRows,
            false));
        tileTexture.write(0, 0, TiledLights.WIDTH, written, tileTexels);
    }

    /** The tiles' texture the pass reads: the one last written, or null for none. */
    DepthGpu.Texture tileTexture() {
        return tileTexture;
    }

    /**
     * Uploads the sections of the game's light changed since the last frame, or all of a grid made anew; while
     * stand-ins are kept, drawn or not, each into the second texture too, without their blocks' light. Called in every
     * frame with lights placed, before their blocks are written, even one that then writes none (all behind the
     * camera), so the textures keep up as the player turns round and the frame's take-over counts what they hold.
     */
    private void uploadGameLight(GameLightGrid grid) {
        if (gameLightTexture == null) {
            gameLightTexture = gridTexture("Luminel game light");
        }
        if (grid == null) {
            return;
        }
        if (grid != uploadedGameLight) {
            grid.uploadAllAgain();
            uploadedGameLight = grid;
        }
        grid.blankRecycled(gameLightTexture::write, withoutTexture == null ? null : withoutTexture::write);
        StandIns kept = gameLight.standIns();
        if (kept == null || !kept.follows(grid)) {
            grid.upload(gameLightTexture::write);
            return;
        }
        if (withoutTexture == null) {
            withoutTexture = gridTexture("Luminel game light without stand-ins");
            kept.texturedAnew();
        }
        if (kept != mirroredInto) {
            kept.texturedAnew();
            mirroredInto = kept;
        }
        kept.upload(gameLightTexture::write, withoutTexture::write);
    }

    /**
     * Uploads the surface grid's sections changed since the last frame and its palette; the texture is blanked first
     * for a grid made anew, and for none, so it never shows another grid's colors.
     */
    private void uploadSurfaces(GameLightGrid grid) {
        if (surfaceTexture == null) {
            surfaceTexture = gridTexture("Luminel surfaces");
            paletteTexture = gpu.texture("Luminel surface palette", SurfacePalette.TEXTURE_WIDTH,
                SurfacePalette.TEXTURE_HEIGHT, false);
            surfaces.palette().uploadAgain();
            surfacesStale = true;
        }
        if (grid != uploadedSurfaces || surfacesStale) {
            if (grid == null) {
                GridBlanks.whole(surfaceTexture::write);
            }
            surfacesStale = false;
            uploadedSurfaces = grid;
            if (grid != null) {
                grid.uploadAllAgain();
            }
        }
        surfaces.palette().upload(paletteTexture::write);
        if (grid != null) {
            grid.blankRecycled(surfaceTexture::write, null);
            grid.upload(surfaceTexture::write);
        }
    }

    /** A buffer for so many rows of the tiles' texture. */
    private static ByteBuffer tileTexels(int rows) {
        return ByteBuffer.allocateDirect(TiledLights.WIDTH * rows * TiledLights.TEXEL_BYTES);
    }

    private DepthGpu.Texture gridTexture(String label) {
        return gpu.texture(label, GameLightGrid.TEXTURE_WIDTH, GameLightGrid.TEXTURE_HEIGHT, false);
    }

    /** The GPU's subpixel bits and depth format ({@link GpuFacts#said}), for the status, once a frame is readied. */
    public String gpuSummary() {
        GpuFacts facts = gpu.facts();
        return facts == null ? "not read yet, no frame readied" : facts.said();
    }

    /**
     * The pass's times on the GPU, or that none are timed yet (on macOS the pass is timed only while read), and what
     * the volumes and the grids cost the CPU.
     */
    @Override
    public String report() {
        String pass = gpu.clock().report();
        String translucents = gpu.translucentClock().report();
        String beams = haze.report();
        return (pass == null ? PassTiming.GAME.notTimedYet(PassTimes.PASS) : pass)
            + (translucents == null ? "" : "; " + translucents) + (beams == null ? "" : "; " + beams)
            + "; draw " + drawCost + "; " + volumes.report()
            + (uploadedGameLight == null ? "" : "; " + uploadedGameLight.report())
            + (uploadedSurfaces == null ? "" : "; " + surfaces.report())
            + (standIns == null ? "" : "; " + standIns.report());
    }

    /**
     * The pass's average and worst time on the GPU, what handing a lit frame to the GPU cost the processor, and what
     * choosing the lights, the volumes, the game's light, the surfaces and the stand-ins cost it, and at what
     * resolution it shades, for the debug screen.
     */
    @Override
    public String debugSummary() {
        double work = registry.choiceCost().averageMillis() + volumes.frameMillis()
            + (uploadedGameLight == null ? 0 : uploadedGameLight.frameMillis())
            + (uploadedSurfaces == null ? 0 : surfaces.frameMillis()) + (standIns == null ? 0 : standIns.frameMillis());
        String summary = gpu.clock().times().summary(drawCost, work);
        String resolution = resolutionNote();
        if (resolution == null) {
            return summary;
        }
        return summary == null ? resolution : summary + ", " + resolution;
    }

    /** What the debug screen says of the last lit frame's resolution: nothing at full, unless less was refused. */
    private String resolutionNote() {
        return switch (drawnSpacing) {
            case 2 -> "half resolution";
            case 3 -> "third resolution";
            case 4 -> "quarter resolution";
            default -> gpu.halfRefused() ? "half resolution refused" : null;
        };
    }

    /** Frees the textures, the grids and the volumes as another backend takes over; all are made again when drawn. */
    @Override
    public void release() {
        drawnSpacing = 0;
        drewTranslucentHalf = false;
        close(volumeTexture);
        tileTextures.clear(DepthLights::close);
        close(gameLightTexture);
        close(withoutTexture);
        close(surfaceTexture);
        close(paletteTexture);
        close(maskTexture);
        maskTexture = null;
        maskImages.forget();
        surfaceTexture = null;
        paletteTexture = null;
        volumeTexture = null;
        tileTexture = null;
        tilesWritten.forget();
        gameLightTexture = null;
        withoutTexture = null;
        standInsDrawn = false;
        gpu.lightParticles(null);
        gpu.lightHand(null);
        particleCamera = null;
        leaveLevel();
        forgetTimes();
        haze.release();
        gpu.release();
        blocksWritten.clear();
    }

    /** Drops the grids, the stand-ins and the volumes of the level the player has left. */
    @Override
    public void leaveLevel() {
        occlusion.leaveLevel();
        gameLight.leaveLevel();
        surfaces.leaveLevel();
        surfacesStale = true;
        shipShadows.clear();
        volumes.clear();
        uploadedGameLight = null;
        uploadedSurfaces = null;
        mirroredInto = null;
        standIns = null;
        forgetDrawn();
    }

    /** Releases references to the last frame once there are no lights. */
    private void forgetDrawn() {
        haze.forget();
        translucentFrame = null;
        translucentPass = null;
        translucentReaches = null;
        heldEnds.clear();
        ownBlocks.none();
        maskImages.forgetLights();
    }

    private static void close(DepthGpu.Texture texture) {
        if (texture != null) {
            texture.close();
        }
    }

    /**
     * Notes a block's new state, as the client level changes it, for the occlusion and surface grids, and its state
     * before for the stand-ins.
     */
    public void blockChanged(BlockPos pos, BlockState before, BlockState state) {
        occlusion.blockChanged(pos, state);
        surfaces.blockChanged(pos);
        gameLight.blockChanged(pos.getX(), pos.getY(), pos.getZ(), before, state);
    }

    /** Notes a chunk arriving in the client level. */
    public void chunkArrived(ChunkAccess chunk) {
        occlusion.chunkArrived(chunk);
        gameLight.chunkArrived(chunk);
        surfaces.chunkArrived(chunk);
    }

    /** Notes a chunk leaving the client level. */
    public void chunkLeft(ChunkAccess chunk) {
        occlusion.chunkLeft(chunk);
        gameLight.chunkLeft(chunk);
        surfaces.chunkLeft(chunk);
    }

    /** Notes the game's light changing in a section of the client level, by its section coordinates. */
    public void lightChanged(int sectionX, int sectionY, int sectionZ) {
        gameLight.lightChanged(sectionX, sectionY, sectionZ);
    }

    /** Notes the game beginning to build a section of the terrain again, by its section coordinates, on any thread. */
    public void terrainBuilding(int sectionX, int sectionY, int sectionZ) {
        gameLight.terrainBuilding(sectionX, sectionY, sectionZ);
    }

    /** Notes the game swapping a section's built mesh in, drawn from then on, by section coordinates, on any thread. */
    public void terrainShown(int sectionX, int sectionY, int sectionZ) {
        gameLight.terrainShown(sectionX, sectionY, sectionZ);
    }

    /** Whether the blocks of Sable's ships stop light, where the version draws ships' shadows. */
    public boolean shipShadows() {
        return shipShadowsOn;
    }

    /** Lets ships' blocks stop light from the next frame, or holds ships' shadows off, as the play tests do. */
    public void shipShadows(boolean on) {
        shipShadowsOn = on;
    }

    /** Fogs the lights with the game's own fog from the next frame, or draws them unfogged, as the play tests do. */
    public void gameFog(boolean on) {
        gameFogOn = on;
    }

    /** Whether translucent geometry is to be lit by a second pass: the player's setting, or a command's. */
    public boolean translucents() {
        return translucentsOn;
    }

    /** Whether a second pass lights translucent geometry outside a shader pack: the version has one, and it is on. */
    public boolean lightsTranslucents() {
        return translucentsOn && gpu.translucentsFollow();
    }

    /** Whether the game's transparency by shader is on: Fabulous graphics, or 26.3's improved transparency. */
    public boolean shaderTransparency() {
        return gpu.shaderTransparency();
    }

    /** Lights translucent geometry by a second pass from the next frame, or leaves it unlit. */
    public void translucents(boolean on) {
        translucentsOn = on;
    }

    /** Whether spot lights' beams are to be drawn in the air: the player's setting, or a command's. */
    public boolean beams() {
        return beamsOn;
    }

    /** Whether they are drawn: with them on, on a version that can, the device not having refused to. */
    public boolean beamsDrawn() {
        return beamsOn && haze.draws();
    }

    /** Draws spot lights' beams in the air from the next frame, or none. */
    public void beams(boolean on) {
        beamsOn = on;
        VisibilityVolume.beams = on;
    }

    /** Leaves pixels marked full-bright as drawn from the next frame, once a mod marks, or lights them as any. */
    public void fullBright(boolean on) {
        fullBrightOn = on;
    }

    /** Whether pixels marked full-bright are to be left as drawn: the player's setting, or a command's. */
    public boolean fullBright() {
        return fullBrightOn;
    }

    /** Whether the frame leaves marked pixels as drawn: it can, a mod marks, and no shader pack drew the picture. */
    private boolean honoursFullBright(Frame frame) {
        return fullBrightOn && !frame.shaderPack() && registry.marksFullBright();
    }

    /** Pulls mods' quads toward the camera from the next frame, or draws them where they lie. */
    public void quadPull(boolean on) {
        quadPullOn = on;
    }

    /** Leaves the second pass out of frames with nothing it lights in reach from the next, or draws it in all. */
    public void translucentSkip(boolean on) {
        translucentSkip = on;
    }

    /**
     * What became of the second pass of the frame last lit: {@code drawn}; {@code left out}, as nothing it would light
     * lay within reach; or {@code none}, the frame having no such pass.
     */
    public String secondPassSummary() {
        return switch (secondPass) {
            case NONE -> "none";
            case DRAWN -> "drawn";
            case LEFT_OUT -> "left out";
        };
    }

    /** Takes surfaces' colors from the surface grid too from the next frame, or off the picture alone. */
    public void surfaceGrid(boolean on) {
        surfaceGridOn = on;
    }

    /** Has beams in the air worked out at every pixel, for the play tests to hold others to, or as players have it. */
    public void hazeAtEveryPixel(boolean every) {
        haze.atEveryPixel(every);
    }

    /** How many beams the last frame drew. */
    public int hazeBeams() {
        return haze.beamsDrawn();
    }

    /** The size of the target beams add up in, or null while none is kept. */
    public String hazeTarget() {
        return haze.targetKept();
    }

    /** Has a surface within the depth's noise of a world axis face along it from the next frame, or as rebuilt. */
    public void faceNormals(boolean on) {
        faceNormalsOn = on;
    }

    /** Has the pass read the depth as coarse as a 24-bit buffer's at 3840 by 2054 from the next frame, or as it is. */
    public void coarseDepth(boolean on) {
        coarseDepth = on;
    }

    /**
     * Has the sky's light on a surface yield to the lights adding to it from the next frame, as an eye adapted to them
     * sees it, or keeps it whole, drawn by the same shader.
     */
    public void moonYield(boolean on) {
        moonYieldOn = on;
    }

    /**
     * Has a frame whose sky's light yields to the lights, with no light standing in, drawn by the sky path from the
     * next frame, or by the stand-in shader as it was before that path.
     */
    public void skyPath(boolean on) {
        skyPathOn = on;
    }

    /**
     * Has a light standing in aboard a ship light the world round it as its blocks' game light would there from the
     * next frame, or not.
     */
    public void shipStandIns(boolean on) {
        shipStandInsOn = on;
    }

    /**
     * Has a pixel try only the lights its tile and its depth's bin both hold from the next frame, as players have it,
     * or every light its tile lists, every bin holding every light.
     */
    public void depthBins(boolean on) {
        depthBinsOn = on;
        tiled.holdBinsWhole(!on);
    }

    /**
     * Has a pixel read its tile's set cut to its depth's bin from the next frame, as players have it, or its tile's
     * whole set, always while the bins are held whole.
     */
    public void depthCells(boolean on) {
        tiled.cutIntoCells(on);
    }

    /**
     * Has each light's clear box reach into the whole layers of solid blocks beside it from the next frame, as
     * players have it, or stop at its clear cells' middles.
     */
    public void clearBoxesIntoSolid(boolean on) {
        volumes.reachIntoSolid(on);
    }

    /**
     * Whether the bins of depth hold the lights apart, how many held any in the frame last lit and how many it cut into
     * cells, and what cutting has cost the CPU of late, for the status.
     */
    public String binsSummary() {
        return (depthBinsOn ? "on, " : "off, ") + tiled.binsHolding() + " of " + DepthBins.COUNT
            + " holding lights and " + tiled.binsCut() + " cut into cells last frame, cutting " + tiled.cellsCost();
    }

    /**
     * Has the pass read a texel of the game light's grids once for the blocks sharing it from the next frame, or once
     * for each block, as before.
     */
    public void texelsShared(boolean on) {
        texelsShared = on;
    }

    /**
     * Has a pixel on a light's own block skip the lights standing in from the next frame, as players have it, and the
     * half-resolution pass leave such a pixel as shown where only they reach it; or shade it with them, as before.
     */
    public void ownSkip(boolean on) {
        ownSkipOn = on;
    }

    /**
     * Has the programs drawing lights through their masks draw every frame from the next, or only one with such a
     * light, as players have it; whether the last that asked for them was drawn by those made for it.
     */
    public boolean masksAlways(boolean always) {
        masksAlways = always;
        if (always) {
            maskTexture();
        }
        return maskFormDrawn;
    }

    /** Has a stand-in frame work a pixel's surface out that way from the next frame. */
    public void surfaceWork(SurfaceWork work) {
        surfaceWork = work;
    }

    /**
     * The shader the frame last lit was drawn by: {@code plain}, screened into the scene; {@code sky}, the sky path;
     * {@code stand-in}, the stand-in shader, or {@code stand-in fading}, its variant while a light standing in fades,
     * each followed by {@code per light} for its variant working a pixel's surface out for each light, and that by
     * {@code split} where the once variant drew the pixels near the camera; {@code none} before any.
     */
    public String shadingSummary() {
        return lastShading == null ? "none" : lastShading.said + (lastSplit ? ShadingCounts.SPLIT : "");
    }

    /**
     * A reader's own window onto how many frames were lit by each shader, opening now, which says them as
     * {@link #shadingSummary} names them, and how many of those at half the resolution where any were.
     */
    public ShadingCounts.Window shadingWindow() {
        return shadings.window();
    }

    /**
     * The stand-in shader for a frame's lights: its variant crossing them by their fade while one placed so fades, each
     * with its variant working a pixel's surface out for each light unless they show on every surface alike
     * ({@code surfacesAlike}, {@link LightBlocks#surfacesAlike}).
     */
    private static DepthGpu.Shading standInShading(List<? extends DrawnLight> lights, boolean surfacesAlike) {
        for (DrawnLight light : lights) {
            if (light.placedStandingIn() && light.fade() < 1F) {
                return surfacesAlike ? DepthGpu.Shading.STAND_IN_FADING : DepthGpu.Shading.STAND_IN_FADING_PER_LIGHT;
            }
        }
        return surfacesAlike ? DepthGpu.Shading.STAND_IN : DepthGpu.Shading.STAND_IN_PER_LIGHT;
    }

    /**
     * What the screen held in the frame last lit, for the status: the view slopes it spans, from the projection the
     * level is drawn through, or unknown where the version cannot say; and how many of the frame's lights were written,
     * those wholly past its sides or behind the camera left out.
     */
    public String screenSummary() {
        String spans = screen.known() ? String.format(Locale.ROOT, "slopes %.2f to %.2f across, %.2f to %.2f up",
            screen.leastX(), screen.mostX(), screen.leastY(), screen.mostY()) : "unknown";
        return spans + ", " + lastWritten + " of " + lastHanded + " lights written";
    }

    /** How many frames the pass has been drawn in, for the play tests' watch. */
    public long litFrames() {
        return litFrames;
    }

    /** Has the passes shade the pixels {@code detail} says from the next frame. */
    public void lightDetail(LightDetail detail) {
        lightDetail = detail;
        drawnSpacing = 0;
        drewTranslucentHalf = false;
    }

    /**
     * Forgets both passes' GPU times and what cutting into cells cost, so the next report covers only the frames drawn
     * from now on.
     */
    public void forgetPassTimes() {
        gpu.clock().forget();
        gpu.translucentClock().forget();
        tiled.cellsCost().clear();
    }

    /** Which pixels the passes shade, as set. */
    public LightDetail lightDetail() {
        return lightDetail;
    }

    /**
     * What the sky's light did in the frame last lit: {@code on}, yielding to the lights; {@code kept} whole on that
     * path, as the play tests hold it; or {@code no sky}, the game light's texture holding none round the camera; and
     * how many sections of the texture hold it.
     */
    public String moonYieldSummary() {
        String sky = uploadedGameLight == null ? ""
            : ", sky light in " + uploadedGameLight.sectionsShowingSky() + " of " + SectionWindow.SLOTS + " sections";
        if (!moonYields) {
            return "no sky" + sky;
        }
        return (moonYieldOn ? "on" : "kept") + sky;
    }

    /** Whether the frame last drawn shaded its first pass at only some pixels. */
    public boolean drewHalf() {
        return drawnSpacing > 1;
    }

    /** How far apart the pixels lie the frame last drawn shaded its first pass at, 1 for every one; 0 with none lit. */
    public int drawnSpacing() {
        return drawnSpacing;
    }

    /** Has the second pass shade only the pixels the first does from the next frame, or always every one. */
    public void translucentHalf(boolean on) {
        translucentHalfOn = on;
    }

    /** Whether the frame last drawn shaded its second pass at only some pixels. */
    public boolean drewTranslucentHalf() {
        return drewTranslucentHalf;
    }

    /** Whether the device refused the target of half the resolution, so the first pass shades at full from then on. */
    public boolean halfRefused() {
        return gpu.halfRefused();
    }

    /** Has the game's particles take the lights from the next frame, or leaves them in the game's light alone. */
    public void particles(boolean on) {
        particlesOn = on;
    }

    /** Whether the game's particles take the lights outside a shader pack: on, and its particle shaders its own. */
    public boolean lightsParticles() {
        return particlesOn && particleShaders.own();
    }

    /** How many batches of particles Luminel's particle shader drew in the last frame. */
    public int particleBatches() {
        return particleBatches;
    }

    /** Has the first-person hand take the lights from the next frame, or leaves it in the game's light alone. */
    public void hand(boolean on) {
        handOn = on;
    }

    /** Whether the first-person hand and what it holds take the lights outside a shader pack. */
    public boolean lightsHand() {
        return handOn;
    }

    /** How often the game took the hand's lightmap in place of its own in the frame before. */
    public int handSwaps() {
        return handSwaps;
    }

    /** Whether the frame before drew the hand's lightmap, as it does while a light reaches round the camera. */
    public boolean handLightmapDrawn() {
        return handLightmapDrawnBefore;
    }

    /** Whether the game's particle shaders are its own, read as the game loads its resources. */
    public ParticleShaders particleShaders() {
        return particleShaders;
    }

    /** The grids of the ships whose blocks may shadow the frame's lights, as kept. */
    public ShipGrids shipGrids() {
        return occlusion.ships();
    }

    /** The game's light without stand-in blocks as kept, drawn with or not, or null while there is none. */
    public StandIns standInsKept() {
        return gameLight.standIns();
    }

    /** How many of those blocks, each as {@code BlockCells} packs it, a light's game light is taken out for now. */
    public int standsInFor(long[] blocks) {
        StandIns drawn = standInsNow();
        return drawn == null ? 0 : drawn.standsInFor(blocks);
    }

    /** Whether a light lying in those blocks is within range of standing in for them ({@link StandIns#inRange}). */
    public boolean standsInRange(long[] blocks) {
        StandIns drawn = standInsNow();
        return drawn != null && drawn.inRange(blocks);
    }

    /**
     * The sections the game light's textures hold as read, of the window's, as last drawn with: the first grid's, and
     * the second's with whether the frame was handed it, for the play tests.
     */
    public String gridsShown() {
        StandIns kept = gameLight.standIns();
        String handed = kept != null && kept.handed(uploadedGameLight) ? " handed" : " unhanded";
        return (uploadedGameLight == null ? "none" : uploadedGameLight.sectionsShown()) + " "
            + (kept == null ? "none" : kept.sectionsShown() + handed);
    }

    /**
     * What waits for the terrain to show it as the frame before was drawn, for the play tests' watch: the builds in
     * hand, the first grid's sections whose change of light waits and the stand-ins' ({@link StandIns#changesWaiting}).
     */
    public String changesWaiting() {
        StandIns kept = gameLight.standIns();
        return gameLight.buildsInHand() + " "
            + (uploadedGameLight == null ? "none" : uploadedGameLight.changesWaiting()) + " "
            + (kept == null ? "none" : kept.changesWaiting());
    }

    /**
     * How far a light has taken its blocks over as the stand-ins stood after the frame before, as a frame would hand
     * it ({@link #standInTakenOver}), for the play tests' watch.
     */
    public float takenOverNow(DrawnLight light) {
        return standInTakenOver(light);
    }

    /**
     * Whether the frame before drew a light where it was drawn before, not where it is set, as a block it came to lie
     * in or left gave off light the terrain did not show yet ({@link HeldEnds}), for the play tests' watch.
     */
    public boolean heldEnds(DrawnLight light) {
        return heldEnds.holds(light);
    }

    /** Whether it holds its copies of the main target, which it frees a few seconds after the last lit frame. */
    public boolean holdsCopies() {
        return copies.held();
    }

    /** How the game light grids take a change of light or of a block, for the status ({@link TerrainShown#summary}). */
    public String terrainSummary() {
        return gameLight.terrainSummary();
    }

    /** What the lights told to stand in do now, for the status ({@link StandIns#summary}). */
    public String standInsSummary() {
        return StandIns.summary(standInsNow(), registry.standInLights(), registry.standInBoxes(),
            registry.standingInAboard());
    }

    /**
     * What the last frame drawn cost the render thread and what it left to do, for the play tests' timings: the whole
     * draw, the volumes, the mask and the stand-ins in nanoseconds, the volumes at work, the mask's planes marked of
     * those held, the volumes made so far, whether the stand-ins have settled and how often they were worked out.
     */
    public record FrameWork(long drawNanos, long volumesNanos, long maskNanos, long standInsNanos, int atWork,
        int marked, int planes, long made, boolean standInsSettled, int workedOut) {
    }

    /**
     * Has the client's workers work out the volumes and mark the mask, or the render thread at once, as the play
     * tests hold it to compare pictures.
     */
    public void volumesOnWorkers(boolean on) {
        volumes.onWorkers(on);
    }

    /** What the last frame drawn cost and left to do ({@link FrameWork}). */
    public FrameWork frameWork() {
        StandIns kept = gameLight.standIns();
        return new FrameWork(frameCost.lastNanos(), volumes.lastFrameNanos(), volumes.lastMaskNanos(),
            kept == null ? 0 : kept.lastFrameNanos(), volumes.atWork(), volumes.planesMarked(), volumes.planes(),
            volumes.made(), kept == null || kept.settled(), kept == null ? 0 : kept.workedOut());
    }

    /** The stand-ins kept while the frame last drawn could have lights stand in, or null. */
    private StandIns standInsNow() {
        return standInsDrawn ? gameLight.standIns() : null;
    }

    /** What became of a frame's second pass, over translucent geometry. */
    private enum SecondPass {
        NONE,
        DRAWN,
        LEFT_OUT
    }

    /** How a stand-in frame works a pixel's surface out. */
    public enum SurfaceWork {
        /**
         * As players have it: once where the frame's lights show on every surface alike; else once for the pixels near
         * the camera and for each light past them where they show alike near ({@link LightBlocks#surfacesAlikeNear}),
         * or for each light throughout.
         */
        ONCE,
        /** For each light throughout, as before. */
        EACH,
        /** Once throughout, alike or not: wrong past {@link LightBlocks#ONCE_WITHIN}, the play tests' control. */
        WHOLE
    }
}
