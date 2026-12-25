package dev.luminel;

import com.google.gson.JsonElement;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitFrame;
import dev.luminel.api.engine.EngineSide;
import dev.luminel.api.engine.StatusBuilder;
import dev.luminel.backend.Backend;
import dev.luminel.backend.BackendSelector;
import dev.luminel.backend.Frame;
import dev.luminel.backend.FramePick;
import dev.luminel.client.ClientConfig;
import dev.luminel.client.LevelSeen;
//? if >=1.21.11 && <26.1
import dev.luminel.client.PreparingScreen;
import dev.luminel.client.SettingsScreen;
import dev.luminel.client.TestLights;
import dev.luminel.compat.ApiCopies;
import dev.luminel.compat.InstalledMods;
import dev.luminel.compat.Iris;
import dev.luminel.compat.Sable;
import dev.luminel.lightfiles.LightFileLoader;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.LightRegistry;
import dev.luminel.lights.Sight;
import dev.luminel.lights.Viewpoint;
import dev.luminel.render.DebugOverlay;
import dev.luminel.render.DepthLightRenderer;
import dev.luminel.render.DepthLights;
import dev.luminel.render.LevelBlockLights;
import dev.luminel.render.LevelEntityLights;
import dev.luminel.render.PackLights;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fStack;

/**
 * The library on a client: the registry behind the API and the backends it draws with. The loader's entry point starts
 * it ({@link #start}), ticks it and tells it of chunks; its mixins tell it of blocks and light through
 * {@link StartedClient}. Each frame the render wiring calls {@link #beforeLevel} before the level is drawn, then
 * {@link #drawFrame} once the world is on the main target. All on the client's main thread, where the API starts on
 * the first tick.
 */
public final class LuminelClient {
    /** Blocks across a chunk. */
    private static final int CHUNK_BLOCKS = 16;
    /** The mods that draw the terrain in the game's place, whose sections our renderer then cannot read. */
    private static final List<String> TERRAIN_RENDERERS = List.of("sodium", "embeddium");

    private final List<Backend> backends;
    private final BackendSelector selector;
    /** Each frame's pick, made once so the status holds for the whole frame. */
    private final FramePick framePick;
    private final LightRegistry registry;
    private final Iris iris;
    /** Sable's ships, read each frame where Sable is installed. */
    private final Sable sable;
    /** Our own renderer, told of the level's chunks, blocks and light. */
    private final DepthLights depthLights;
    /** The lights drawn as lines while {@code /luminel debug} is on. */
    private final DebugOverlay debug = new DebugOverlay();
    /** The lights {@code /luminel} has placed, kept here as a loader may register the command again. */
    private final TestLights testLights = new TestLights();
    /** The lights resource packs' light files give (docs/light-files.md). */
    private final PackLights packLights;
    /** The backend that drew the last frame; none until one has. */
    private Backend active = Backend.NONE;
    /** How many lights the last frame handed its backend, fading ones among them. */
    private int drawnLights;
    /** How many quads mods added to the last frame announced. */
    private int drawnQuads;
    /** The frame whose overlay quads wait for a later moment, with their corners and textures; null while none do. */
    private Frame overlayFrame;
    private ByteBuffer overlayCorners;
    private List<String> overlayTextures;
    /** Whether the waiting overlay quads go on once the translucent terrain is drawn, not once the level is. */
    private boolean overlayAfterTranslucents;
    /** Whether a shader pack was in use when last noted. */
    private boolean shaderPackInUse;
    /** Whether the pack in use declares Luminel's contract; the shader-pack backend reads this, not Iris. */
    private boolean packDeclaresContract;
    /** Whether solid blocks stop the lights that ask: the player's setting, or the command's. */
    private boolean shadows;
    /** The most lights drawn, where the backend takes more. */
    private int maxLights;
    /** The folder holding the player's settings. */
    private final Path configDir;
    /** Whether the settings screen is to be opened on the next tick, once the chat its command came from has closed. */
    private boolean settingsAsked;
    /** Whether the debug screen shows Luminel's line. */
    private boolean debugLine;
    /** Whether the API has been started, which the first tick does, and whether a frame has picked a backend since. */
    private boolean started;
    private boolean framed;
    /** The level the player is in as last seen by a tick or a frame, so that leaving it is seen at once. */
    private final LevelSeen<ClientLevel> level = new LevelSeen<>();
    /** Watches each frame's lights for the play tests; null while none. */
    private FrameWatcher watcher;

    /** Watches each frame's lights as handed to the backend, so the play tests can read their easing between ticks. */
    @FunctionalInterface
    public interface FrameWatcher {
        /** A frame's lights as handed to the backend, {@code partialTick} of the way from the last tick to the next. */
        void frame(float partialTick, List<? extends DrawnLight> lights);
    }

    /** Starts the client for a loader's entry point; {@code configDir} holds the player's settings. */
    public static LuminelClient start(InstalledMods mods, Path configDir) {
        LuminelClient client = new LuminelClient(mods, ClientConfig.load(configDir), configDir);
        StartedClient.started(client);
        PlayTests.offer(client, mods);
        return client;
    }

    /** Makes the client with this version's backends, best first unless the player's settings put another first. */
    private LuminelClient(InstalledMods mods, ClientConfig config, Path configDir) {
        iris = Iris.of(mods);
        sable = Sable.of(mods);
        packLights = new PackLights(mods::loaded);
        registry = new LightRegistry(sable, LuminelClient::partialTick, () -> Minecraft.getInstance().level);
        depthLights = new DepthLights(new DepthLightRenderer(), registry, sable,
            TERRAIN_RENDERERS.stream().noneMatch(mods::loaded));
        backends = Backends.make(mods, () -> packDeclaresContract, depthLights);
        selector = new BackendSelector(backends, config.preferredBackend());
        selector.drawUnderShaderPacks(config.drawUnderShaderPacks());
        framePick = new FramePick(selector);
        shadows = config.shadows();
        depthLights.translucents(config.translucents());
        depthLights.beams(config.beams());
        depthLights.lightDetail(config.lightDetail());
        depthLights.fullBright(config.fullBright());
        maxLights = config.maxLights();
        this.configDir = configDir;
        debugLine = config.debugLine();
        Luminel.LOGGER.info("Luminel started; backends {}, best first; Iris {}; lights under shader packs {}; shadows"
            + " {}; translucents {}; beams {}; at most {} lights drawn; light detail {}; full-bright marks {};"
            + " debug line {}; {}",
            selector.ids(), iris.present() ? "present" : "absent",
            config.drawUnderShaderPacks() ? "drawn" : "not drawn", shadows ? "on" : "off",
            config.translucents() ? "on" : "off", config.beams() ? "on" : "off",
            config.maxLights() == ClientConfig.BACKENDS_CAP ? "as many as the backend takes" : config.maxLights(),
            config.lightDetail().word(), config.fullBright() ? "kept" : "lit",
            config.debugLine() ? "shown" : "hidden", sable.describe());
        if (config.preferredBackend() != null && !selector.ids().contains(config.preferredBackend())) {
            Luminel.LOGGER.warn("No backend called {} on this version, as config/luminel.json asks; Luminel picks as"
                + " if it said {}", config.preferredBackend(), ClientConfig.AUTO);
        }
        ApiCopies.warnOfCopies();
    }

    /**
     * A client tick: starts the API on the first, leaves the level once the player has, and runs the leases down unless
     * the game is paused or the level frozen ({@code /tick freeze}), when the tickers renewing them stop.
     */
    public void tick() {
        if (!started) {
            started = true;
            publishStatus();
            EngineSide.start(registry);
        }
        noteLevel();
        if (!Minecraft.getInstance().isPaused()) {
            registry.tick(levelRuns());
            packLights.tick();
        }
        //? if >=1.21.11 && <26.1 {
        if (active == depthLights && !shaderPackInUse) {
            PreparingScreen.tick(Minecraft.getInstance());
        }
        //?}
        if (settingsAsked) {
            settingsAsked = false;
            SettingsScreen.show(new SettingsScreen(this, null));
        }
    }

    /**
     * Lets lights fade while the game is paused, as for a frozen level, so a change of settings made then is seen. The
     * settings screen calls it each tick.
     */
    public void tickPaused() {
        if (Minecraft.getInstance().isPaused()) {
            registry.tick(false);
        }
    }

    /** Opens the settings screen on the next tick. */
    public void askSettings() {
        settingsAsked = true;
    }

    /** Whether the client's level runs: not frozen, or stepping ({@code /tick step}), as its block entities tick. */
    private static boolean levelRuns() {
        //? if >=1.21.1 {
        ClientLevel now = Minecraft.getInstance().level;
        return now == null || now.tickRateManager().runsNormally();
        //?} else
        /*return true;*/
    }

    /** Leaves the level last seen once the player is no longer in it. */
    private void noteLevel() {
        if (level.left(Minecraft.getInstance().level)) {
            leaveLevel();
        }
    }

    /** Takes every light away and drops all kept of the level at once: no frame is drawn on the title screen. */
    private void leaveLevel() {
        packLights.leaveLevel();
        registry.leaveLevel();
        sable.leaveLevel();
        backends.forEach(Backend::leaveLevel);
        overlayFrame = null;
    }

    /**
     * Before the level is drawn: notes the shader pack, picks the backend and has it draw if it draws inside the pack's
     * lighting, which reads the lights as it draws the level; every other backend draws in {@link #drawFrame}.
     */
    public void beforeLevel(Frame frame) {
        noteLevel();
        noteShaderPack();
        depthLights.beforeLevel(frame.cameraPos(), shaderPackInUse);
        if (activate(framePick.beforeLevel()).capabilities().insideShaderPack()) {
            drawWithActive(frame);
        }
    }

    /**
     * Once the world is on the main target: has the backend picked before the level draw unless {@link #beforeLevel}
     * did, then tells mods and draws their quads.
     */
    public void drawFrame(Frame frame) {
        noteLevel();
        if (!activate(framePick.drawing()).capabilities().insideShaderPack()) {
            drawWithActive(frame);
        }
        drawnQuads = 0;
        overlayFrame = null;
        if (active.capabilities().ontoPicture() && registry.announces()) {
            announce(frame);
        }
    }

    /**
     * Whether a frame may have anything to draw on the level: a light is placed or was drawn last frame, or a mod
     * draws after the lights. Asked where handing the frame over has a cost of its own.
     */
    public boolean mayDraw() {
        return registry.count() > 0 || drawnLights > 0 || registry.announces();
    }

    /** Whether anything waits for this frame's translucent terrain: the backend to light it, or overlay quads. */
    public boolean awaitsTranslucents() {
        return active.awaitsTranslucents() || overlayFrame != null && overlayAfterTranslucents;
    }

    /** Just before the translucent terrain is drawn, where the version's wiring hands that moment over. */
    public void beforeTranslucents() {
        active.beforeTranslucents();
    }

    /**
     * Once the translucent terrain is on the main target: has the backend that lit the opaque world light it, then
     * draws the overlay quads waiting for this moment.
     */
    public void afterTranslucents() {
        active.drawTranslucents();
        if (overlayAfterTranslucents) {
            drawOverlayQuads();
        } else if (overlayFrame != null) {
            active.keepOverlayDepth(overlayFrame);
        }
    }

    /** Whether a backend is to be told of the moment before what the game draws on top of everything. */
    public boolean drawsInAir() {
        return active.drawsInAir();
    }

    /** Just before the game empties the level's depth to draw on top of everything. */
    public void beforeOnTop() {
        active.beforeOnTop();
    }

    /** Once the whole level is drawn: the overlay quads still waiting, as with Fabulous graphics, then the air. */
    public void afterLevel() {
        drawOverlayQuads();
        active.afterLevel();
    }

    /**
     * Tells the mods drawing after the lights ({@code LuminelApi.drawAfterLights}) that the light is drawn, then draws
     * the quads they added, the overlay quads now or at the later moment the backend names.
     */
    private void announce(Frame frame) {
        Vec3 camera = frame.cameraPos();
        LitFrame lit = EngineSide.newFrame(frame.modelView(), camera.x, camera.y, camera.z, (float) partialTick());
        Frame drawn = frame.drawnWith(false, shaderPackInUse);
        withLevelView(drawn, () -> announce(drawn, lit));
        drawnQuads = lit.beforeTranslucents().size();
        overlayCorners = EngineSide.corners(lit.afterTranslucents());
        overlayTextures = EngineSide.textures(lit.afterTranslucents());
        if (!overlayCorners.hasRemaining()) {
            return;
        }
        overlayFrame = drawn;
        Backend.OverlayMoment moment = active.overlayMoment(drawn);
        overlayAfterTranslucents = moment == Backend.OverlayMoment.AFTER_TRANSLUCENTS;
        if (moment == Backend.OverlayMoment.WITH_QUADS) {
            drawOverlayQuads();
        }
    }

    private void announce(Frame frame, LitFrame lit) {
        registry.announce(lit);
        ByteBuffer corners = EngineSide.corners(lit.beforeTranslucents());
        if (corners.hasRemaining()) {
            active.drawQuads(frame, corners, EngineSide.textures(lit.beforeTranslucents()), false);
        }
    }

    /** Draws the overlay quads that wait, if any do, over what has been drawn since they were added. */
    private void drawOverlayQuads() {
        Frame frame = overlayFrame;
        overlayFrame = null;
        if (frame != null) {
            withLevelView(frame, () -> active.drawQuads(frame, overlayCorners, overlayTextures, true));
        }
    }

    /**
     * Runs that with the level's view on the model-view stack, as the game has taken it off where the lights are drawn
     * after the level.
     */
    private static void withLevelView(Frame frame, Runnable drawing) {
        //? if >=1.21.1 {
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.set(frame.modelView());
        //?} else {
        /*var modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.last().pose().set(frame.modelView());
        *///?}
        applyModelView();
        try {
            drawing.run();
        } finally {
            //? if >=1.21.1 {
            modelView.popMatrix();
            //?} else {
            /*modelView.popPose();
            *///?}
            applyModelView();
        }
    }

    /** Before 1.21.11 the game's shaders see a changed model-view matrix only when told. */
    private static void applyModelView() {
        //? if <1.21.11
        /*RenderSystem.applyModelViewMatrix();*/
    }

    /** Makes the frame's pick the active backend, releasing the last if another takes over; publishes the status. */
    private Backend activate(Backend picked) {
        if (picked != active) {
            active.release();
            active = picked;
        }
        framed = true;
        publishStatus();
        return active;
    }

    /**
     * Chooses the lights the active backend takes and has it draw them, with shadows only if it draws them, the player
     * has them on and a chosen light asks. While nothing draws, no ship is read and no pack light placed.
     */
    private void drawWithActive(Frame frame) {
        Vec3 camera = frame.cameraPos();
        float partialTick = (float) partialTick();
        if (active != Backend.NONE) {
            sable.frame(Minecraft.getInstance().level, camera.x, camera.y, camera.z);
        }
        packLights.frame(active != Backend.NONE, Minecraft.getInstance().level, camera);
        double viewDistance = Minecraft.getInstance().options.getEffectiveRenderDistance() * CHUNK_BLOCKS;
        Viewpoint view = new Viewpoint(camera.x, camera.y, camera.z, partialTick, viewDistance,
            sightThrough(frame.cullFrustum()));
        boolean shadowsDrawn = shadows && active.capabilities().shadows();
        // Only our renderer keeps their shadows, which Veil and shader packs draw their own way.
        registry.drawsFar(shadowsDrawn && active.capabilities().ontoPicture());
        List<? extends DrawnLight> lights = registry.frame(view, mostDrawn(), active.kinds());
        boolean drawn = false;
        try {
            drawnLights = lights.size();
            if (watcher != null) {
                watcher.frame(partialTick, lights);
            }
            active.draw(frame.drawnWith(shadowsDrawn && anyShadowed(lights), shaderPackInUse), lights);
            drawn = true;
        } finally {
            registry.noteShown(drawn ? active::showed : light -> false);
        }
    }

    private static boolean anyShadowed(List<? extends DrawnLight> lights) {
        for (DrawnLight light : lights) {
            if (light.shadows()) {
                return true;
            }
        }
        return false;
    }

    /** Notes a block's new state as the client level changes it, with its state before. */
    public void blockChanged(BlockPos pos, BlockState before, BlockState state) {
        depthLights.blockChanged(pos, before, state);
        packLights.blockChanged(pos, state);
    }

    /** Notes a chunk arriving in the client level. */
    public void chunkArrived(ChunkAccess chunk) {
        depthLights.chunkArrived(chunk);
        packLights.chunkArrived(chunk);
    }

    /** Notes the game's light changing in a section of the client level, by its section coordinates. */
    public void lightChanged(int sectionX, int sectionY, int sectionZ) {
        depthLights.lightChanged(sectionX, sectionY, sectionZ);
    }

    /** Notes the game beginning to build a section of the terrain again, by its section coordinates, on any thread. */
    public void terrainBuilding(int sectionX, int sectionY, int sectionZ) {
        depthLights.terrainBuilding(sectionX, sectionY, sectionZ);
    }

    /** Notes the game swapping a section's built mesh in, drawn from then on, by section coordinates, on any thread. */
    public void terrainShown(int sectionX, int sectionY, int sectionZ) {
        depthLights.terrainShown(sectionX, sectionY, sectionZ);
    }

    /** Notes a chunk leaving the client level. */
    public void chunkLeft(ChunkAccess chunk) {
        depthLights.chunkLeft(chunk);
        packLights.chunkLeft(chunk);
    }

    /** What the camera sees through the frustum the game culled the level by; everything when the frame has none. */
    private static Sight sightThrough(Frustum frustum) {
        if (frustum == null) {
            return Sight.EVERYTHING;
        }
        return (minX, minY, minZ, maxX, maxY, maxZ) -> frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
    }

    /** Notes whether a shader pack is in use, once a frame before the level is drawn, for the pick and the log. */
    private void noteShaderPack() {
        boolean inUse = iris.shaderPackInUse();
        boolean declares = inUse && iris.packDeclaresContract();
        selector.shaderPack(inUse);
        if (inUse != shaderPackInUse || declares != packDeclaresContract) {
            shaderPackInUse = inUse;
            packDeclaresContract = declares;
            Luminel.LOGGER.info("Iris shader pack {}; {}", inUse ? "in use" : "off", underShaderPack(inUse, declares));
        }
    }

    /** What happens to the lights under a shader pack or none, for the log. */
    private String underShaderPack(boolean inUse, boolean declares) {
        if (!inUse) {
            return "the lights are drawn as usual";
        }
        if (declares) {
            return "the pack declares Luminel's contract and lights its world with the lights itself"
                + " (docs/shader-packs.md)";
        }
        if (selector.drawsUnderShaderPacks()) {
            return "the lights are drawn over the pack's picture";
        }
        return "no light is drawn under it, so mods keep their own fallbacks (drawUnderShaderPacks in"
            + " config/luminel.json draws the lights over the pack's picture)";
    }

    /** Whether a shader pack was in use when last noted, earlier this frame. */
    public boolean shaderPackInUse() {
        return shaderPackInUse;
    }

    /** Whether solid blocks stop the lights that ask, as the player's setting or the command has it. */
    public boolean shadows() {
        return shadows;
    }

    /** Turns shadows on or off from the next frame. */
    public void shadows(boolean on) {
        shadows = on;
    }

    /** Whether translucent geometry is lit by a second pass: our renderer draws, outside a shader pack, with it on. */
    public boolean translucentsLit() {
        return active == depthLights && !shaderPackInUse && depthLights.lightsTranslucents();
    }

    /** Whether spot lights' beams show in the air now: our own renderer draws them, outside a shader pack. */
    public boolean beamsDrawn() {
        return active == depthLights && !shaderPackInUse && depthLights.beamsDrawn();
    }

    /** Whether the lights are drawn now without what only our renderer has: by another, or over a shader pack. */
    public boolean drawnByOthers() {
        return active != Backend.NONE && (active != depthLights || shaderPackInUse);
    }

    /** Whether art a mod marks full-bright is left as drawn where the lights are drawn now. */
    public boolean fullBrightKept() {
        return active.capabilities().keepsFullBright() && !shaderPackInUse;
    }

    /** Whether the game's particles take the lights where they are drawn now. */
    public boolean particlesLit() {
        return active == depthLights && !shaderPackInUse && depthLights.lightsParticles();
    }

    /** Whether the first-person hand and what it holds take the lights now. */
    public boolean handLit() {
        return active == depthLights && !shaderPackInUse && depthLights.lightsHand();
    }

    /** Shows each frame's lights from the next frame on to what watches them, or to nothing for null. */
    public void watchFrames(FrameWatcher watching) {
        watcher = watching;
    }

    /** The backend that drew the last frame. */
    public Backend activeBackend() {
        return active;
    }

    /** How many lights the last frame handed its backend, fading ones among them: at most its maximum. */
    public int drawnLights() {
        return drawnLights;
    }

    /** How many quads mods added to the last frame announced, every mod's together. */
    public int drawnQuads() {
        return drawnQuads;
    }

    /** What picks each frame's backend, which the command and the play tests may hold to one. */
    public BackendSelector selector() {
        return selector;
    }

    public LightRegistry registry() {
        return registry;
    }

    /** Whether lights stand in for their blocks' game light; a shader pack's picture holds no such light to replace. */
    private boolean standInsDrawn() {
        return active.capabilities().standIns() && !shaderPackInUse;
    }

    public boolean debugLine() {
        return debugLine;
    }

    /** Shows Luminel's line on the debug screen or hides it. */
    public void debugLine(boolean show) {
        debugLine = show;
    }

    /** The most lights drawn where the backend takes more, or {@link ClientConfig#BACKENDS_CAP}. */
    public int maxLights() {
        return maxLights;
    }

    /** Draws at most that many lights from the next frame. */
    public void maxLights(int most) {
        maxLights = most;
    }

    /** The most lights the active backend is handed: its own cap, or the player's setting where lower. */
    private int mostDrawn() {
        return Math.min(active.maxLights(), maxLights);
    }

    /** Keeps settings in the player's file by their names there; where it can't, they last until a restart. */
    public ClientConfig.Saved keep(Map<String, JsonElement> settings) {
        try {
            ClientConfig.save(configDir, settings);
            return ClientConfig.Saved.KEPT;
        } catch (IOException | RuntimeException e) {
            Luminel.LOGGER.warn("Luminel could not keep {} in {}", settings.keySet(), configDir, e);
            return e instanceof ClientConfig.BrokenFile ? ClientConfig.Saved.BROKEN_FILE
                : ClientConfig.Saved.NOT_WRITTEN;
        }
    }

    public DebugOverlay debug() {
        return debug;
    }

    public TestLights testLights() {
        return testLights;
    }

    public Iris iris() {
        return iris;
    }

    public Sable sable() {
        return sable;
    }

    /** Our own renderer, for the commands that ask what it keeps and hold its ships' shadows off. */
    public DepthLights depthLights() {
        return depthLights;
    }

    /** What reads the resource packs' light files, which the loader's entry point has the game call. */
    public LightFileLoader lightFiles() {
        return packLights.files();
    }

    /** The lights resource packs give items and entities, as kept for the level the player is in. */
    public LevelEntityLights entityLights() {
        return packLights.entities();
    }

    /** The lights resource packs give blocks, as kept for the level the player is in. */
    public LevelBlockLights blockLights() {
        return packLights.blocks();
    }

    /**
     * Tells the API what can be drawn now, publishing only when that has changed; the most lights only once a frame has
     * picked its backend.
     */
    private void publishStatus() {
        StatusBuilder built = new StatusBuilder().backend(active.id()).drawing(active != Backend.NONE)
            .kinds(active.kinds()).shaderPack(shaderPackInUse).shadows(shadows && active.capabilities().shadows())
            .standIns(standInsDrawn()).afterLights(active.capabilities().ontoPicture())
            .keepsFullBright(fullBrightKept()).spotMasks(active.capabilities().spotMasks())
            .haze(beamsDrawn());
        if (framed) {
            built.maxLights(mostDrawn());
        }
        LightStatus now = built.build();
        if (!now.equals(registry.status())) {
            registry.publish(now);
        }
    }

    /**
     * How far the frame falls between two ticks, set as the frame begins, so a mod's renderer asking a light's fade
     * mid-frame gets the frame's own.
     */
    private static double partialTick() {
        //? if >=1.21.11 {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        //?} else if >=1.21.1 {
        /*return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        *///?} else
        /*return Minecraft.getInstance().getFrameTime();*/
    }
}
