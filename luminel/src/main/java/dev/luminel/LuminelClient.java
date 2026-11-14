package dev.luminel;

import dev.luminel.api.Lights;
import dev.luminel.backend.Backend;
import dev.luminel.backend.BackendSelector;
import dev.luminel.backend.VeilBackend;
import dev.luminel.compat.Iris;
import dev.luminel.render.ShapingSetting;
import java.util.List;

/**
 * The library as it runs on a client: the registry behind the API and the settings the command changes. The loader's
 * entry point makes one as the client starts, handing it this version's own renderer ({@code render.OwnRenderer}), and
 * its version's render wiring hooks the game's events to it.
 */
public final class LuminelClient {
    private final LightRegistry registry;
    private final ShapingSetting shaping;
    private final Iris iris;
    /** Whether a shader pack was in use when last noted. */
    private boolean shaderPackInUse;

    /**
     * Starts the client half: {@code ownRenderer} is this version's own renderer, preferred over Veil's lights where
     * both could draw, {@code shaping} the setting it reads, and the API is installed for other mods.
     */
    public LuminelClient(Backend ownRenderer, ShapingSetting shaping, Iris iris) {
        this.shaping = shaping;
        this.iris = iris;
        BackendSelector selector = new BackendSelector(List.of(ownRenderer, new VeilBackend()));
        registry = new LightRegistry(selector);
        Lights.install(registry);
        Luminel.LOGGER.info("Luminel started; Iris {}", iris.present() ? "present" : "absent");
    }

    /**
     * Notes whether a shader pack is in use this frame, logging the change, and answers it: the lights draw on under
     * one, but later in the frame, over the pack's picture.
     */
    public boolean noteShaderPack() {
        boolean inUse = iris.shaderPackInUse();
        if (inUse != shaderPackInUse) {
            shaderPackInUse = inUse;
            Luminel.LOGGER.info("Iris shader pack {}; the lights are drawn {}", inUse ? "in use" : "off",
                inUse ? "over the pack's picture" : "as usual");
        }
        return inUse;
    }

    /** Whether a shader pack was in use when last noted, earlier this frame. */
    public boolean shaderPackInUse() {
        return shaderPackInUse;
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
