package dev.luminel;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LuminelApi;
import dev.luminel.backend.Backend;
import dev.luminel.backend.BackendSelector;
import dev.luminel.backend.Frame;
import dev.luminel.blocks.BlockLightLoader;
import dev.luminel.client.ClientConfig;
import dev.luminel.client.DebugOverlay;
import dev.luminel.compat.ApiCopies;
import dev.luminel.compat.Iris;
import dev.luminel.compat.Sable;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.LightRegistry;
import dev.luminel.lights.Sight;
import dev.luminel.lights.Viewpoint;
import dev.luminel.render.GameLightGrid;
import dev.luminel.render.LevelBlockLights;
import dev.luminel.render.LevelGameLight;
import dev.luminel.render.LevelOcclusion;
import dev.luminel.render.OcclusionGrid;
import dev.luminel.render.ShipShadows;
import dev.luminel.render.StandIns;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
 * command changes. The loader's entry point makes one as the client starts, handing it this version's backends
 * ({@code backend.Backends}) and the player's settings, and calls {@link #tick()} each client tick, and tells it of
 * chunks arriving and leaving and blocks changing, for the blocks that stop light; its version's render wiring calls
 * {@link #beforeLevel} each frame before the level is drawn and {@link #drawFrame} once the world the lights light is
 * on the main target, after which mods that draw over the light are told it is drawn. The API starts on the first
 * tick, on the client's main thread, the only thread that places lights from then on.
 */
public final class LuminelClient {
    /** Blocks in a chunk, to turn the game's render distance into blocks. */
    private static final int CHUNK_BLOCKS = 16;

    /** The backends this version draws with, each told when the player leaves a level. */
    private final List<Backend> backends;
    private final BackendSelector selector;
    private final LightRegistry registry;
    private final Iris iris;
    /** Sable's ships, read each frame where Sable is installed, which the registry places lights aboard. */
    private final Sable sable;
    /** The blocks round the camera that stop light, and aboard ships, kept while lights with shadows need them. */
    private final LevelOcclusion occlusion = new LevelOcclusion();
    /** The ships that may shadow each of the frame's lights, named afresh each frame. */
    private final ShipShadows shipShadows = new ShipShadows(occlusion.ships());
    /** The game's own light round the camera, kept while a backend that reads it draws lights. */
    private final LevelGameLight gameLight = new LevelGameLight();
    /** The lights drawn as lines in the world while {@code /luminel debug} has it on. */
    private final DebugOverlay debug = new DebugOverlay();
    /** The lights resource packs give blocks (docs/block-lights.md), read with the game's resources. */
    private final BlockLightLoader blockLightPacks = new BlockLightLoader();
    private final LevelBlockLights blockLights = new LevelBlockLights(blockLightPacks::rules);
    /** The backend that drew the last frame; none until one has. */
    private Backend active = Backend.NONE;
    /** How many lights the last frame handed its backend, fading ones among them. */
    private int drawnLights;
    /** Whether a shader pack was in use when last noted. */
    private boolean shaderPackInUse;
    /** Whether the shader pack in use, when last noted, declared Luminel's contract, drawing the lights itself. */
    private boolean packDeclaresContract;
    /** Whether solid blocks stop the lights of the groups that ask, as the player's settings or the command say. */
    private boolean shadows;
    /**
     * Whether the blocks of Sable's ships stop light too, where the backend draws ships' shadows: always, but while the
     * play tests hold them off for their negative controls.
     */
    private boolean shipShadowsOn = true;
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
     * Starts the client half: {@code backends} are those this version draws with, in its own order of preference,
     * which the player's settings in {@code config} may change. It
     * warns if another mod's jar carries a copy of the API ({@link ApiCopies}).
     */
    public LuminelClient(List<Backend> backends, Iris iris, Sable sable, ClientConfig config) {
        this.iris = iris;
        this.sable = sable;
        registry = new LightRegistry(sable, LuminelClient::partialTick);
        this.backends = List.copyOf(backends);
        selector = new BackendSelector(backends, config.preferredBackend());
        selector.drawUnderShaderPacks(config.drawUnderShaderPacks());
        shadows = config.shadows();
        Luminel.LOGGER.info("Luminel started; backends {}, best first; Iris {}; lights under shader packs {}; shadows"
            + " {}; {}", selector.ids(), iris.present() ? "present" : "absent",
            config.drawUnderShaderPacks() ? "drawn" : "not drawn", shadows ? "on" : "off", sable.describe());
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
        }
    }

    /**
     * Takes every light away and drops what was kept of the level left, its grids, stand-ins and ships, at once: no
     * frame is drawn on the title screen to drop them.
     */
    private void leaveLevel() {
        registry.leaveLevel();
        occlusion.leaveLevel();
        gameLight.leaveLevel();
        shipShadows.clear();
        sable.leaveLevel();
        backends.forEach(Backend::leaveLevel);
    }

    /**
     * Hands a frame's lights, before the level is drawn, to a backend drawing inside a shader pack's own lighting
     * ({@link Backend#drawsInsideShaderPack()}), as the pack reads them while it draws the level: notes whether a pack
     * is in use, picks the backend, and has it draw if it is such a backend. Every other backend draws later in the
     * frame, from {@link #drawFrame}. {@code partialTick} is how far the frame falls between two ticks.
     */
    public void beforeLevel(Frame frame, float partialTick) {
        noteShaderPack();
        if (pickBackend().drawsInsideShaderPack()) {
            drawWithActive(frame, partialTick);
        }
    }

    /**
     * Draws a frame's lights once the world they light is on the main target: picks the backend that draws them and has
     * it draw, unless it draws inside a shader pack, which {@link #beforeLevel} handed this frame's lights already.
     */
    public void drawFrame(Frame frame, float partialTick) {
        if (!pickBackend().drawsInsideShaderPack()) {
            drawWithActive(frame, partialTick);
        }
        if (active.drawsOntoPicture() && registry.announces()) {
            announce(frame, partialTick);
        }
    }

    /**
     * Tells the mods that draw after the lights ({@code LuminelApi.afterLights}) that this frame's light is on the
     * picture, the game's model-view matrix holding the level's view meanwhile, which the game has taken off again
     * where the lights are drawn once the level is.
     */
    private void announce(Frame frame, float partialTick) {
        Vec3 camera = frame.cameraPos();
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
     * and a light chosen asks for them), hands it the blocks that stop light then unless it keeps its own, with the
     * ships that may shadow the lights and their blocks where it draws ships' shadows, and draws. While nothing draws,
     * as by default under a shader pack, no ship is read and no light placed.
     */
    private void drawWithActive(Frame frame, float partialTick) {
        Vec3 camera = frame.cameraPos();
        if (active != Backend.NONE) {
            sable.frame(Minecraft.getInstance().level, camera.x, camera.y, camera.z);
        }
        blockLights.frame(active != Backend.NONE, Minecraft.getInstance().level, camera);
        double viewDistance = Minecraft.getInstance().options.getEffectiveRenderDistance() * CHUNK_BLOCKS;
        Viewpoint view = new Viewpoint(camera.x, camera.y, camera.z, partialTick, viewDistance,
            sightThrough(frame.cullFrustum()));
        List<? extends DrawnLight> lights = registry.frame(view, active.maxLights(), active.kinds());
        drawnLights = lights.size();
        if (watcher != null) {
            watcher.frame(partialTick, lights);
        }
        boolean shadowed = shadows && active.drawsShadows() && anyShadowed(lights);
        boolean gridded = shadowed && active.needsOcclusionGrid();
        if (gridded && shipShadowsOn && active.drawsShipShadows()) {
            shipShadows.frame(sable.near(), lights, camera);
        } else {
            shipShadows.clear();
        }
        OcclusionGrid grid = occlusion.frame(gridded, shipShadows.ships(), Minecraft.getInstance().level, camera);
        boolean needsGameLight = active.needsGameLight() && !lights.isEmpty();
        GameLightGrid lightGrid = gameLight.frame(needsGameLight, Minecraft.getInstance().level, camera);
        StandIns standIns = gameLight.standIns(lightGrid != null && standInsDrawn(), registry.standInBlocks(),
            registry.standInVersion(), camera);
        active.draw(frame.withShadows(shadowed, grid, grid == null ? null : shipShadows)
            .withGameLight(lightGrid, standIns), lights);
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
        occlusion.blockChanged(pos, state);
        blockLights.blockChanged(pos, state);
    }

    /** Notes a chunk arriving in the client level, for the blocks that stop light. */
    public void chunkArrived(ChunkAccess chunk) {
        occlusion.chunkArrived(chunk);
        gameLight.chunkArrived(chunk);
        blockLights.chunkArrived(chunk);
    }

    /** Notes the game's light changing in a section of the client level, by its section coordinates. */
    public void lightChanged(int sectionX, int sectionY, int sectionZ) {
        gameLight.lightChanged(sectionX, sectionY, sectionZ);
    }

    /** Notes a chunk leaving the client level, for the blocks that stop light. */
    public void chunkLeft(ChunkAccess chunk) {
        occlusion.chunkLeft(chunk);
        gameLight.chunkLeft(chunk);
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
     * Notes whether a shader pack is in use this frame, telling the pick (which stands down under one unless the
     * settings say otherwise) and logging the change, and answers it: under a pack a backend drawing into the game's
     * picture draws later in the frame, over the pack's finished picture.
     */
    public boolean noteShaderPack() {
        boolean inUse = iris.shaderPackInUse();
        boolean declares = inUse && iris.packDeclaresContract();
        selector.shaderPack(inUse);
        if (inUse != shaderPackInUse || declares != packDeclaresContract) {
            shaderPackInUse = inUse;
            packDeclaresContract = declares;
            Luminel.LOGGER.info("Iris shader pack {}; {}", inUse ? "in use" : "off", underShaderPack(inUse, declares));
        }
        return inUse;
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

    /** Whether the blocks of Sable's ships stop light, where the backend draws ships' shadows. */
    public boolean shipShadows() {
        return shipShadowsOn;
    }

    /**
     * Lets the blocks of Sable's ships stop light from the next frame, or holds ships' shadows off, as the play tests'
     * negative controls do.
     */
    public void shipShadows(boolean on) {
        shipShadowsOn = on;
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
        return active.drawsStandIns() && !shaderPackInUse;
    }

    /**
     * How many of those blocks, each as {@link dev.luminel.lights.BlockCells} packs it, a light's game light is
     * taken out for now: those of them that give off light, while the backend drawing has lights stand in.
     */
    public int standsInFor(long[] blocks) {
        StandIns standIns = standInsDrawn() ? gameLight.standIns() : null;
        return standIns == null ? 0 : standIns.standsInFor(blocks);
    }

    /**
     * Whether a light lying in those blocks, each as {@link dev.luminel.lights.BlockCells} packs it, is within range
     * of standing in for them ({@link StandIns#inRange}): false too while the backend drawing has no light stand in or
     * no grid of the game's light is kept round the camera, as none is once no light has been drawn for a while.
     */
    public boolean standsInRange(long[] blocks) {
        StandIns standIns = standInsDrawn() ? gameLight.standIns() : null;
        return standIns != null && standIns.inRange(blocks);
    }

    /**
     * What the lights told to stand in for their blocks' game light do now, for the status: how many they are, how
     * many blocks they stand in for between them, how many of them are out of range, too far from the camera for it,
     * and how many stand in for none, as one lying in no block that gives off light, following a pose or aboard a ship
     * does, so that a mod's mistake shows.
     */
    public String standInsSummary() {
        Set<Long> blocks = new HashSet<>();
        int outOfRange = 0;
        int forNone = 0;
        List<long[]> lights = registry.standInLights();
        for (long[] lain : lights) {
            if (standsInFor(lain) > 0) {
                Arrays.stream(lain).filter(block -> standsInFor(new long[] {block}) > 0).forEach(blocks::add);
            } else if (lain.length > 0 && !standsInRange(lain)) {
                outOfRange++;
            } else {
                forNone++;
            }
        }
        return lights.size() + " lights for " + blocks.size() + " blocks"
            + (outOfRange == 0 ? "" : ", " + outOfRange + " out of range")
            + (forNone == 0 ? "" : ", " + forNone + " of them for none");
    }

    public DebugOverlay debug() {
        return debug;
    }

    public Iris iris() {
        return iris;
    }

    public Sable sable() {
        return sable;
    }

    /** The blocks that stop light, round the camera and aboard ships, as kept for the level the player is in. */
    public LevelOcclusion occlusion() {
        return occlusion;
    }

    /** The game's own light round the camera, as kept for the level the player is in. */
    public LevelGameLight gameLight() {
        return gameLight;
    }

    /** What reads the lights resource packs give blocks, which the loader's entry point has the game call. */
    public BlockLightLoader blockLightPacks() {
        return blockLightPacks;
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
        LightStatus now = was.backend(active.id()).drawing(active != Backend.NONE).maxLights(active.maxLights())
            .kinds(active.kinds()).shaderPack(shaderPackInUse).shadows(shadows && active.drawsShadows())
            .standIns(standInsDrawn()).afterLights(active.drawsOntoPicture());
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
