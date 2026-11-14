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

    /**
     * Starts the client half: {@code ownRenderer} is this version's depth renderer, preferred over Veil's lights where
     * both could draw, {@code shaping} the setting it reads, and the API is installed for other mods.
     */
    public LightspikeClient(Backend ownRenderer, ShapingSetting shaping, Iris iris) {
        this.shaping = shaping;
        this.iris = iris;
        BackendSelector selector = new BackendSelector(List.of(ownRenderer, new VeilBackend()), iris::shaderPackInUse);
        registry = new LightRegistry(selector);
        Lights.install(registry);
        Lightspike.LOGGER.info("Lightspike started; Iris {}", iris.present() ? "present" : "absent");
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
