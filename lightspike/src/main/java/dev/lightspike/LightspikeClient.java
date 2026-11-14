package dev.lightspike;

import dev.lightspike.api.Lights;
import dev.lightspike.backend.Backend;
import dev.lightspike.backend.BackendSelector;
import dev.lightspike.backend.VeilBackend;
import dev.lightspike.compat.Iris;
import dev.lightspike.render.ShapingSetting;
import java.util.List;

/**
 * The library as it runs on a client: the registry behind the API and the settings the command changes. The loader's
 * platform makes one as the client starts, handing it this version's own renderer, and wires the game's events to it.
 */
public final class LightspikeClient {
    private final LightRegistry registry;
    private final ShapingSetting shaping;
    private final Iris iris;
    /** Whether a shader pack was in use when last noted. */
    private boolean shaderPackInUse;

    /**
     * Starts the client half: {@code ownRenderer} is this version's depth renderer, preferred over Veil's lights where
     * both could draw, {@code shaping} the setting it reads, and the API is installed for other mods.
     */
    public LightspikeClient(Backend ownRenderer, ShapingSetting shaping, Iris iris) {
        this.shaping = shaping;
        this.iris = iris;
        BackendSelector selector = new BackendSelector(List.of(ownRenderer, new VeilBackend()));
        registry = new LightRegistry(selector);
        Lights.install(registry);
        Lightspike.LOGGER.info("Lightspike started; Iris {}", iris.present() ? "present" : "absent");
    }

    /** Notes whether a shader pack is in use this frame, logging the change, since the lights draw on under one. */
    public void noteShaderPack() {
        boolean inUse = iris.shaderPackInUse();
        if (inUse == shaderPackInUse) {
            return;
        }
        shaderPackInUse = inUse;
        Lightspike.LOGGER.info("Iris shader pack {}; the lights are drawn {}", inUse ? "in use" : "off",
            inUse ? "over the pack's picture" : "as usual");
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
}
