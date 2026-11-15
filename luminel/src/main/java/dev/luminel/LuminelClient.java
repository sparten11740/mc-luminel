package dev.luminel;

import dev.luminel.api.LightStatus;
import dev.luminel.api.LuminelApi;
import dev.luminel.backend.Backend;
import dev.luminel.backend.BackendSelector;
import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Frame;
import dev.luminel.client.ClientConfig;
import dev.luminel.compat.Iris;
import dev.luminel.lights.LightRegistry;
import dev.luminel.lights.Sight;
import dev.luminel.lights.Viewpoint;
import dev.luminel.render.ShapingSetting;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The library as it runs on a client: the registry behind the API, the backends it may draw with, and the settings the
 * command changes. The loader's entry point makes one as the client starts, handing it this version's backends
 * ({@code backend.Backends}) and the player's settings, and calls {@link #tick()} each client tick; its version's
 * render wiring calls {@link #drawFrame} each frame. The API starts on the first tick, on the client's main thread, the
 * only thread that places lights from then on.
 */
public final class LuminelClient {
    /** Blocks in a chunk, to turn the game's render distance into blocks. */
    private static final int CHUNK_BLOCKS = 16;

    private final BackendSelector selector;
    private final LightRegistry registry = new LightRegistry();
    private final ShapingSetting shaping;
    private final Iris iris;
    /** The backend that drew the last frame; none until one has. */
    private Backend active = Backend.NONE;
    /** How many lights the last frame handed its backend, fading ones among them. */
    private int drawnLights;
    /** Whether a shader pack was in use when last noted. */
    private boolean shaderPackInUse;
    /** Whether solid blocks stop the lights of the groups that ask, as the player's settings or the command say. */
    private boolean shadows;
    /** Whether the API has been started, which the first tick does. */
    private boolean started;
    /** The level the player was in at the last tick, so that leaving it is seen. */
    private ClientLevel level;

    /**
     * Starts the client half: {@code backends} are those this version draws with, in its own order of preference,
     * which the player's settings in {@code config} may change; {@code shaping} is the setting our renderer reads.
     */
    public LuminelClient(List<Backend> backends, ShapingSetting shaping, Iris iris, ClientConfig config) {
        this.shaping = shaping;
        this.iris = iris;
        selector = new BackendSelector(backends, config.preferredBackend());
        selector.drawUnderShaderPacks(config.drawUnderShaderPacks());
        shadows = config.shadows();
        Luminel.LOGGER.info("Luminel started; backends {}, best first; Iris {}; lights under shader packs {}; shadows"
            + " {}", selector.ids(), iris.present() ? "present" : "absent",
            config.drawUnderShaderPacks() ? "drawn" : "not drawn", shadows ? "on" : "off");
        if (config.preferredBackend() != null && !selector.ids().contains(config.preferredBackend())) {
            Luminel.LOGGER.warn("No backend called {} on this version, as config/luminel.json asks; Luminel picks as"
                + " if it said {}", config.preferredBackend(), ClientConfig.AUTO);
        }
    }

    /**
     * A client tick: starts the API on the first, handing it the registry and what was called before; takes every
     * light away when the player has left the level they were in; runs the leases down.
     */
    public void tick() {
        if (!started) {
            started = true;
            publishStatus();
            LuminelApi.start(registry);
        }
        ClientLevel now = Minecraft.getInstance().level;
        if (now != level && level != null) {
            registry.leaveLevel();
        }
        level = now;
        registry.tick();
    }

    /**
     * Draws a frame's lights: picks the backend that draws them, the one that drew before letting go of what it keeps
     * drawn when another takes over, chooses the lights it takes from where the frame is seen and what is in sight,
     * and has it draw them. {@code partialTick} is how far the frame falls between two ticks.
     */
    public void drawFrame(Frame frame, float partialTick) {
        Backend picked = selector.pick();
        if (picked != active) {
            active.release();
            active = picked;
        }
        publishStatus();
        Vec3 camera = frame.cameraPos();
        double viewDistance = Minecraft.getInstance().options.getEffectiveRenderDistance() * CHUNK_BLOCKS;
        Viewpoint view = new Viewpoint(camera.x, camera.y, camera.z, partialTick, viewDistance,
            sightThrough(frame.cullFrustum()));
        List<? extends DrawnLight> lights = registry.frame(view, active.maxLights());
        drawnLights = lights.size();
        active.draw(frame, lights);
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
     * settings say otherwise) and logging the change, and answers it: under a pack the lights, when drawn at all, go
     * later in the frame, over the pack's picture.
     */
    public boolean noteShaderPack() {
        boolean inUse = iris.shaderPackInUse();
        selector.shaderPack(inUse);
        if (inUse != shaderPackInUse) {
            shaderPackInUse = inUse;
            Luminel.LOGGER.info("Iris shader pack {}; {}", inUse ? "in use" : "off", underShaderPack(inUse));
        }
        return inUse;
    }

    /** What happens to the lights with a shader pack in use or not, for the log. */
    private String underShaderPack(boolean inUse) {
        if (!inUse) {
            return "the lights are drawn as usual";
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

    public ShapingSetting shaping() {
        return shaping;
    }

    public Iris iris() {
        return iris;
    }

    /** Tells the API what can be drawn now, when that has changed. */
    private void publishStatus() {
        LightStatus now = LightStatus.of(active.id(), active != Backend.NONE, active.maxLights(), active.kinds(),
            shaderPackInUse, shadows && active.drawsShadows());
        if (!now.equals(registry.status())) {
            registry.publish(now);
        }
    }
}
