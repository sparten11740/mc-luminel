package dev.luminel;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LuminelApi;
import dev.luminel.backend.Backend;
import dev.luminel.backend.BackendSelector;
import dev.luminel.backend.Frame;
import dev.luminel.lightfiles.LightFileLoader;
import dev.luminel.client.ClientConfig;
import dev.luminel.client.TestLights;
import dev.luminel.compat.ApiCopies;
import dev.luminel.compat.InstalledMods;
import dev.luminel.compat.Iris;
import dev.luminel.compat.Sable;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.LightRegistry;
import dev.luminel.lights.Sight;
import dev.luminel.lights.Viewpoint;
import dev.luminel.render.DebugOverlay;
import dev.luminel.render.DepthLightRenderer;
import dev.luminel.render.DepthLights;
import dev.luminel.render.LevelBlockLights;
import dev.luminel.render.LevelEntityLights;
import java.nio.file.Path;
import java.util.List;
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
 * The library as it runs on a client: the registry behind the API, the backends it may draw with, and the settings the
 * command changes. The loader's entry point starts one as the client starts ({@link #start}), calls {@link #tick()}
 * each client tick and tells it of chunks arriving and leaving, and the loader's mixins tell it of blocks and light
 * changing ({@link StartedClient}); its version's render wiring calls {@link #beforeLevel} each frame before the level
 * is drawn and {@link #drawFrame} once the world the lights light is on the main target, after which mods that draw
 * over the light are told it is drawn. The API starts on the first tick, on the client's main thread, the only thread
 * that places lights from then on.
 */
public final class LuminelClient {
    /** Blocks in a chunk, to turn the game's render distance into blocks. */
    private static final int CHUNK_BLOCKS = 16;
    /** The mods that light held items and entities in the game's own light, by id, which light files warn of. */
    private static final List<String> DYNAMIC_LIGHTS_MODS = List.of("lambdynlights", "sodiumdynamiclights",
        "ryoamiclights");

    /** The backends this version draws with, each told when the player leaves a level. */
    private final List<Backend> backends;
    private final BackendSelector selector;
    private final LightRegistry registry;
    private final Iris iris;
    /** Sable's ships, read each frame where Sable is installed, which the registry places lights aboard. */
    private final Sable sable;
    /** Our own renderer among the backends, which is told of the level's chunks, blocks and light. */
    private final DepthLights depthLights;
    /** The lights drawn as lines in the world while {@code /luminel debug} has it on. */
    private final DebugOverlay debug = new DebugOverlay();
    /** The lights {@code /luminel} has placed, kept here as a loader may register the command again. */
    private final TestLights testLights = new TestLights();
    /** The resource packs' light files (docs/light-files.md), read with the game's resources. */
    private final LightFileLoader lightFiles;
    private final LevelBlockLights blockLights;
    /** The lights resource packs give items and entities, each following its entity. */
    private final LevelEntityLights entityLights;
    /** The backend that drew the last frame; none until one has. */
    private Backend active = Backend.NONE;
    /** How many lights the last frame handed its backend, fading ones among them. */
    private int drawnLights;
    /** Whether a shader pack was in use when last noted. */
    private boolean shaderPackInUse;
    /**
     * Whether the shader pack in use, when last noted, declared Luminel's contract, drawing the lights itself; the
     * shader-pack backend reads it rather than ask Iris again.
     */
    private boolean packDeclaresContract;
    /** Whether solid blocks stop the lights of the groups that ask, as the player's settings or the command say. */
    private boolean shadows;
    /** The player's settings, read as the game started. */
    private final ClientConfig config;
    /** Whether the API has been started, which the first tick does. */
    private boolean started;
    /** The level the player was in at the last tick, so that leaving it is seen. */
    private ClientLevel level;
    /** What is shown each frame's lights as they are handed to the backend, for the play tests; null while nothing. */
    private FrameWatcher watcher;

    /**
     * Something shown each frame's lights as they are handed to the backend, with how far the frame falls between two
     * ticks, as the play tests read the colour each frame draws a light with, eased between ticks.
     */
    @FunctionalInterface
    public interface FrameWatcher {
        /** A frame's lights as handed to the backend, {@code partialTick} of the way from the last tick to the next. */
        void frame(float partialTick, List<? extends DrawnLight> lights);
    }

    /**
     * Starts the client half for a loader's entry point: {@code mods} is what its loader says of other mods, {@code
     * configDir} the folder holding the player's settings. The loaders' mixins reach the client through {@link
     * StartedClient}, and the play tests' commands are handed it where Blockpilot is loaded.
     */
    public static LuminelClient start(InstalledMods mods, Path configDir) {
        LuminelClient client = new LuminelClient(mods, ClientConfig.load(configDir));
        StartedClient.started(client);
        PlayTests.offer(client, mods);
        return client;
    }

    /**
     * Makes the client with this version's backends, in its own order of preference, which the player's settings in
     * {@code config} may change. It warns if another mod's jar carries a copy of the API ({@link ApiCopies}).
     */
    private LuminelClient(InstalledMods mods, ClientConfig config) {
        iris = Iris.of(mods);
        sable = Sable.of(mods);
        lightFiles = new LightFileLoader(DYNAMIC_LIGHTS_MODS.stream().filter(mods::loaded).findFirst().orElse(null));
        blockLights = new LevelBlockLights(lightFiles::blockRules);
        entityLights = new LevelEntityLights(lightFiles::entityRules);
        registry = new LightRegistry(sable, LuminelClient::partialTick);
        depthLights = new DepthLights(new DepthLightRenderer(), registry, sable::near);
        backends = Backends.make(mods, () -> packDeclaresContract, depthLights);
        selector = new BackendSelector(backends, config.preferredBackend());
        selector.drawUnderShaderPacks(config.drawUnderShaderPacks());
        shadows = config.shadows();
        this.config = config;
        Luminel.LOGGER.info("Luminel started; backends {}, best first; Iris {}; lights under shader packs {}; shadows"
            + " {}; at most {} lights drawn; {}", selector.ids(), iris.present() ? "present" : "absent",
            config.drawUnderShaderPacks() ? "drawn" : "not drawn", shadows ? "on" : "off",
            config.maxLights() == ClientConfig.BACKENDS_CAP ? "as many as the backend takes" : config.maxLights(),
            sable.describe());
        if (config.preferredBackend() != null && !selector.ids().contains(config.preferredBackend())) {
            Luminel.LOGGER.warn("No backend called {} on this version, as config/luminel.json asks; Luminel picks as"
                + " if it said {}", config.preferredBackend(), ClientConfig.AUTO);
        }
        ApiCopies.warnOfCopies();
    }

    /**
     * A client tick: starts the API on the first, handing it the registry and what was called before; takes every
     * light away when the player has left the level they were in, and drops all that was kept of that level; runs the
     * leases down, unless the game is paused.
     * Paused, the level stands still, its block entities and entities untick, so lights renewed or set from their
     * ticks would run out behind the pause screen; the registry's time stands still with them, and so do its fades
     * and flashes.
     */
    public void tick() {
        if (!started) {
            started = true;
            publishStatus();
            LuminelApi.start(registry);
        }
        ClientLevel now = Minecraft.getInstance().level;
        if (now != level && level != null) {
            leaveLevel();
        }
        level = now;
        if (!Minecraft.getInstance().isPaused()) {
            registry.tick();
            entityLights.tick();
        }
    }

    /**
     * Takes every light away and drops what was kept of the level left, its grids, stand-ins and ships, at once: no
     * frame is drawn on the title screen to drop them.
     */
    private void leaveLevel() {
        blockLights.leaveLevel();
        entityLights.leaveLevel();
        registry.leaveLevel();
        sable.leaveLevel();
        backends.forEach(Backend::leaveLevel);
    }

    /**
     * Hands a frame's lights, before the level is drawn, to a backend drawing inside a shader pack's own lighting
     * ({@link dev.luminel.backend.Capabilities#insideShaderPack()}), as the pack reads them while it draws the level:
     * notes whether a pack is in use, picks the backend, and has it draw if it is such a backend. Every other backend
     * draws later in the frame, from {@link #drawFrame}.
     */
    public void beforeLevel(Frame frame) {
        noteShaderPack();
        if (pickBackend().capabilities().insideShaderPack()) {
            drawWithActive(frame);
        }
    }

    /**
     * Draws a frame's lights once the world they light is on the main target: picks the backend that draws them and has
     * it draw, unless it draws inside a shader pack, which {@link #beforeLevel} handed this frame's lights already.
     */
    public void drawFrame(Frame frame) {
        if (!pickBackend().capabilities().insideShaderPack()) {
            drawWithActive(frame);
        }
        if (active.capabilities().ontoPicture() && registry.announces()) {
            announce(frame);
        }
    }

    /**
     * Tells the mods that draw after the lights ({@code LuminelApi.afterLights}) that this frame's light is on the
     * picture, the game's model-view matrix holding the level's view meanwhile, which the game has taken off again
     * where the lights are drawn once the level is.
     */
    private void announce(Frame frame) {
        Vec3 camera = frame.cameraPos();
        float partialTick = (float) partialTick();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.set(frame.modelView());
        applyModelView();
        try {
            registry.announce(new LitFrame(frame.modelView(), camera.x, camera.y, camera.z, partialTick));
        } finally {
            modelView.popMatrix();
            applyModelView();
        }
    }

    /** Has the game's shaders see its model-view matrix as changed, which before 1.21.11 they do only when told. */
    private static void applyModelView() {
        //? if <1.21.11
        /*RenderSystem.applyModelViewMatrix();*/
    }

    /**
     * Picks this frame's backend, the one that drew before letting go of what it keeps drawn when another takes over,
     * and tells the API what is drawn; the backend picked.
     */
    private Backend pickBackend() {
        Backend picked = selector.pick();
        if (picked != active) {
            active.release();
            active = picked;
        }
        publishStatus();
        return active;
    }

    /**
     * Reads the ships near the camera, chooses the lights the active backend takes, of the kinds it draws, from where
     * the frame is seen and what is in sight, tells it whether to draw shadows (it draws them, the player has them on
     * and a light chosen asks for them) and whether a shader pack draws the world, and has it draw. While nothing
     * draws, as by default under a shader pack, no ship is read and no light placed.
     */
    private void drawWithActive(Frame frame) {
        Vec3 camera = frame.cameraPos();
        float partialTick = (float) partialTick();
        if (active != Backend.NONE) {
            sable.frame(Minecraft.getInstance().level, camera.x, camera.y, camera.z);
        }
        blockLights.frame(active != Backend.NONE, Minecraft.getInstance().level, camera);
        entityLights.frame(active != Backend.NONE, Minecraft.getInstance().level, camera);
        double viewDistance = Minecraft.getInstance().options.getEffectiveRenderDistance() * CHUNK_BLOCKS;
        Viewpoint view = new Viewpoint(camera.x, camera.y, camera.z, partialTick, viewDistance,
            sightThrough(frame.cullFrustum()));
        List<? extends DrawnLight> lights = registry.frame(view, config.maxLights(active.maxLights()), active.kinds());
        drawnLights = lights.size();
        if (watcher != null) {
            watcher.frame(partialTick, lights);
        }
        boolean shadowed = shadows && active.capabilities().shadows() && anyShadowed(lights);
        active.draw(frame.drawnWith(shadowed, shaderPackInUse), lights);
        registry.noteShown(active::showed);
    }

    /** Whether any of the lights asks for shadows. */
    private static boolean anyShadowed(List<? extends DrawnLight> lights) {
        for (DrawnLight light : lights) {
            if (light.shadows()) {
                return true;
            }
        }
        return false;
    }

    /** Notes a block's new state, as the client level changes it, for the blocks that stop light. */
    public void blockChanged(BlockPos pos, BlockState state) {
        depthLights.blockChanged(pos, state);
        blockLights.blockChanged(pos, state);
    }

    /** Notes a chunk arriving in the client level. */
    public void chunkArrived(ChunkAccess chunk) {
        depthLights.chunkArrived(chunk);
        blockLights.chunkArrived(chunk);
    }

    /** Notes the game's light changing in a section of the client level, by its section coordinates. */
    public void lightChanged(int sectionX, int sectionY, int sectionZ) {
        depthLights.lightChanged(sectionX, sectionY, sectionZ);
    }

    /** Notes a chunk leaving the client level. */
    public void chunkLeft(ChunkAccess chunk) {
        depthLights.chunkLeft(chunk);
        blockLights.chunkLeft(chunk);
    }

    /**
     * What the camera sees through the frustum the game culled the level by: the level's view without the view
     * bobbing, as wide as the field of view or wider; all of it when the frame has none.
     */
    private static Sight sightThrough(Frustum frustum) {
        if (frustum == null) {
            return Sight.EVERYTHING;
        }
        return (minX, minY, minZ, maxX, maxY, maxZ) -> frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
    }

    /**
     * Notes whether a shader pack is in use this frame, once, before the level is drawn, telling the pick (which
     * stands down under one unless the settings say otherwise) and logging the change: under a pack a backend drawing
     * into the game's picture draws later in the frame, over the pack's finished picture.
     */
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

    /**
     * What happens to the lights with a shader pack in use or not, and declaring Luminel's contract or not, for the
     * log.
     */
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

    /**
     * Whether solid blocks stop the lights of the groups that ask, where the backend can draw shadows: the player's
     * setting, which the command switches until the game restarts.
     */
    public boolean shadows() {
        return shadows;
    }

    /** Turns shadows on or off from the next frame, until the game restarts, whatever the settings say. */
    public void shadows(boolean on) {
        shadows = on;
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

    /**
     * What picks each frame's backend, which the command holds to one backend for comparing them and the play tests
     * for their negative controls.
     */
    public BackendSelector selector() {
        return selector;
    }

    public LightRegistry registry() {
        return registry;
    }

    /**
     * Whether a light told to stand in for its block's game light does now: the backend drawing has lights stand in,
     * and no shader pack draws the world, whose picture is not the game's light on a surface's own colour.
     */
    private boolean standInsDrawn() {
        return active.capabilities().standIns() && !shaderPackInUse;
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
        return lightFiles;
    }

    /** The lights resource packs give items and entities, as kept for the level the player is in. */
    public LevelEntityLights entityLights() {
        return entityLights;
    }

    /** The lights resource packs give blocks, as kept for the level the player is in. */
    public LevelBlockLights blockLights() {
        return blockLights;
    }

    /**
     * Tells the API what can be drawn now, when that has changed: the status as it was, each thing it says set anew,
     * which makes nothing new while nothing changes.
     */
    private void publishStatus() {
        LightStatus was = registry.status();
        LightStatus now = was.backend(active.id()).drawing(active != Backend.NONE)
            .maxLights(config.maxLights(active.maxLights()))
            .kinds(active.kinds()).shaderPack(shaderPackInUse).shadows(shadows && active.capabilities().shadows())
            .standIns(standInsDrawn()).afterLights(active.capabilities().ontoPicture());
        if (!now.equals(was)) {
            registry.publish(now);
        }
    }

    /**
     * How far the frame being drawn falls between two ticks, as the game's timer gives the render events: set as the
     * frame begins, before any tick or renderer of it, so it holds for the whole frame, as a mod's renderer asks how
     * strongly a light is shown.
     */
    private static double partialTick() {
        //? if >=1.21.11 {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        //?} else
        /*return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);*/
    }
}
