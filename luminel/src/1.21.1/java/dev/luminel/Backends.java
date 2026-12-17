package dev.luminel;

import dev.luminel.backend.Backend;
import dev.luminel.compat.InstalledMods;
//? if veil {
import dev.luminel.compat.Veil;
//?}
import dev.luminel.render.DepthLights;
import dev.luminel.render.RegisteredLightsTexture;
import dev.luminel.render.ShaderPackBackend;
//? if veil {
import dev.luminel.render.VeilBackend;
//?}
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The backends 1.21.1 draws with, best first: a shader pack declaring Luminel's contract, our renderer in plain OpenGL
 * and Veil's lights, which cost more; the player may put Veil first.
 */
public final class Backends {
    private Backends() {
    }

    /**
     * This version's backends, best first: {@code mods} says whether Veil is there, {@code packDeclares} whether the
     * shader pack in use declares the contract.
     */
    public static List<Backend> make(InstalledMods mods, BooleanSupplier packDeclares, DepthLights ours) {
        //? if veil {
        return List.of(new ShaderPackBackend(packDeclares, new RegisteredLightsTexture()), ours,
            new VeilBackend(Veil.of(mods)));
        //?} else {
        /*return List.of(new ShaderPackBackend(packDeclares, new RegisteredLightsTexture()), ours);
        *///?}
    }
}
