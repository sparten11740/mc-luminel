package dev.luminel.lights;

import static dev.luminel.Luminel.LOGGER;

import com.simibubi.create.content.contraptions.Contraption; // planted: reflected-names
import dev.blockpilot.api.Blockpilot; // planted: blockpilot-names
import dev.luminel.Luminel;
import dev.luminel.LuminelClient; // planted: layers
import dev.luminel.api.Light;
import dev.luminel.backend.Backend; // planted: layers
import dev.luminel.lights.InPlay;
import dev.luminel.render.DepthLights; // planted: layers
import dev.ryanhcode.sable.companion.SableCompanion; // planted: reflected-names
import foundry.veil.api.client.render.VeilRenderSystem; // planted: veil-names
import java.util.List;
import net.fabricmc.api.ClientModInitializer; // planted: loader-names
import net.irisshaders.iris.api.v0.IrisApi; // planted: reflected-names
import net.neoforged.bus.api.IEventBus; // planted: loader-names

/** Planted: what the lights package may not name; reflection's strings, as "net.irisshaders.iris.Iris", it may. */
final class Layered {
    private static final String IRIS = "net.irisshaders.iris.Iris";
    private static final String VEIL = "foundry.veil.Veil";

    /** A name given in full counts as an import does. */
    Object client() {
        return dev.luminel.client.ClientConfig.DEFAULTS; // planted: layers
    }

    /** Luminel, its id and log, every package may name. */
    String id() {
        return Luminel.MOD_ID + dev.luminel.Luminel.MOD_ID;
    }
}
