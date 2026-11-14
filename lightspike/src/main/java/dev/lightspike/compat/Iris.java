package dev.lightspike.compat;

import dev.lightspike.Lightspike;
import java.lang.reflect.Method;

/**
 * Whether Iris is drawing the world with a shader pack, asked of Iris's API by reflection so the library compiles
 * without Iris and runs without it. The lights are drawn over a pack's picture all the same; the answer is reported by
 * the status command and logged when it changes, so what the lights look like under a pack can be judged.
 */
public final class Iris {
    /** Iris's mod id, by which the loader says whether it is there. */
    public static final String MOD_ID = "iris";
    /** Iris's public API, stable across its versions: {@code IrisApi.getInstance().isShaderPackInUse()}. */
    private static final String API_CLASS = "net.irisshaders.iris.api.v0.IrisApi";

    /** The API instance and its question, or null when Iris is not loaded or its API could not be reached. */
    private final Object api;
    private final Method shaderPackInUse;

    /** Looks Iris's API up once; {@code loaded} is whether the loader has Iris. */
    public Iris(boolean loaded) {
        Object foundApi = null;
        Method foundMethod = null;
        if (loaded) {
            try {
                Class<?> apiClass = Class.forName(API_CLASS);
                foundApi = apiClass.getMethod("getInstance").invoke(null);
                foundMethod = apiClass.getMethod("isShaderPackInUse");
            } catch (ReflectiveOperationException | RuntimeException e) {
                Lightspike.LOGGER.warn("Iris is loaded but its API could not be reached; the status reports no"
                    + " shader pack", e);
            }
        }
        api = foundApi;
        shaderPackInUse = foundMethod;
    }

    /** Whether Iris is loaded and its API was found. */
    public boolean present() {
        return shaderPackInUse != null;
    }

    /** Whether a shader pack is drawing the world right now; false without Iris. */
    public boolean shaderPackInUse() {
        if (shaderPackInUse == null) {
            return false;
        }
        try {
            return (Boolean) shaderPackInUse.invoke(api);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }
}
