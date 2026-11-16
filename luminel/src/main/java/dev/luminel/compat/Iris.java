package dev.luminel.compat;

import dev.luminel.Luminel;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;

/**
 * Whether Iris is drawing the world with a shader pack, and whether that pack lights its world with Luminel's lights
 * itself, asked of Iris by reflection so the library compiles without Iris and runs without it. Under a pack every
 * backend drawing into the game's picture stands down unless the player's settings draw the lights there, over the
 * pack's picture; a pack declaring Luminel's contract (docs/shader-packs.md) draws them itself. The answers are
 * reported by the status command and logged when they change.
 *
 * <p>Whether a pack declares the contract is read from the custom textures Iris gathered from its shaders.properties,
 * with the pack's options applied: Iris's public API has no such question, so it is asked of Iris's own classes
 * ({@code Iris.getCurrentPack()}, {@code ShaderPack.getIrisCustomTextureDataMap()}), which have kept these names from
 * Iris 1.8 to 1.11. Should they change, no pack is taken to declare it, and the lights are drawn as for any pack. A
 * question that fails is logged once and not asked again.
 */
public final class Iris {
    /** Iris's mod id, by which the loader says whether it is there. */
    public static final String MOD_ID = "iris";
    /** The namespace of Luminel's texture in the game's texture manager, as a pack names it: luminel:lights. */
    public static final String TEXTURE_NAMESPACE = "luminel";
    /** The texture's path in its namespace. */
    public static final String TEXTURE_PATH = "lights";
    /** The name a pack gives the texture in its properties, which the include declares as its sampler. */
    private static final String SAMPLER = "luminelLights";
    /** Iris's public API, stable across its versions: {@code IrisApi.getInstance().isShaderPackInUse()}. */
    private static final String API_CLASS = "net.irisshaders.iris.api.v0.IrisApi";
    /** Iris's own class holding the pack in use, the pack's class, and the class of a texture named by resource. */
    private static final String IRIS_CLASS = "net.irisshaders.iris.Iris";
    private static final String PACK_CLASS = "net.irisshaders.iris.shaderpack.ShaderPack";
    private static final String RESOURCE_CLASS = "net.irisshaders.iris.shaderpack.texture."
        + "CustomTextureData$ResourceData";

    /** The API instance, or null when Iris is not loaded or its API could not be reached. */
    private final Object api;
    /** Whether Iris's API was found, though its question may since have failed. */
    private final boolean present;
    /** The API's question, or null when it could not be reached or has failed. */
    private Method shaderPackInUse;
    /**
     * Iris's own questions: the pack in use, its custom textures by the names its properties give them, and a
     * texture's namespace and path, asked of a texture of {@link #resourceClass}, which is null when they could not be
     * reached or one has failed.
     */
    private final Method currentPack;
    private final Method customTextures;
    private final Method textureNamespace;
    private final Method texturePath;
    private Class<?> resourceClass;
    /** The pack last asked about, and whether it declares the contract, so that each pack is read once. */
    private Object askedPack;
    private boolean askedDeclares;

    private Iris(boolean loaded) {
        Object foundApi = null;
        Method foundMethod = null;
        Method[] internals = new Method[4];
        Class<?> foundResource = null;
        if (loaded) {
            try {
                Class<?> apiClass = Class.forName(API_CLASS);
                foundApi = apiClass.getMethod("getInstance").invoke(null);
                foundMethod = apiClass.getMethod("isShaderPackInUse");
            } catch (ReflectiveOperationException | RuntimeException e) {
                Luminel.LOGGER.warn("Iris is loaded but its API could not be reached; the status reports no"
                    + " shader pack", e);
            }
            foundResource = findInternals(internals);
        }
        api = foundApi;
        shaderPackInUse = foundMethod;
        present = foundMethod != null;
        currentPack = internals[0];
        customTextures = internals[1];
        textureNamespace = internals[2];
        texturePath = internals[3];
        resourceClass = foundResource;
    }

    /** Looks Iris up once, where the mod list has it. */
    public static Iris of(InstalledMods mods) {
        return new Iris(mods.loaded(MOD_ID));
    }

    /**
     * Finds Iris's own questions about the pack in use, into {@code found}: the pack, its custom textures, and a
     * texture's namespace and path; the class of a texture named by its resource, or null, {@code found} emptied, when
     * any is missing.
     */
    private static Class<?> findInternals(Method[] found) {
        try {
            found[0] = Class.forName(IRIS_CLASS).getMethod("getCurrentPack");
            found[1] = Class.forName(PACK_CLASS).getMethod("getIrisCustomTextureDataMap");
            Class<?> resource = Class.forName(RESOURCE_CLASS);
            found[2] = resource.getMethod("getNamespace");
            found[3] = resource.getMethod("getLocation");
            return resource;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Luminel.LOGGER.warn("Iris's shader packs could not be read; no pack is taken to draw Luminel's lights"
                + " itself", e);
            Arrays.fill(found, null);
            return null;
        }
    }

    /** Whether Iris is loaded and its API was found. */
    public boolean present() {
        return present;
    }

    /** Whether a shader pack is drawing the world right now; false without Iris, and the pack forgotten then. */
    public boolean shaderPackInUse() {
        boolean inUse = false;
        if (shaderPackInUse != null) {
            try {
                inUse = (Boolean) shaderPackInUse.invoke(api);
            } catch (ReflectiveOperationException | RuntimeException e) {
                shaderPackInUse = null;
                Luminel.LOGGER.warn("Iris's API failed; no shader pack is taken to be in use from now on", e);
            }
        }
        if (!inUse) {
            forgetPack();
        }
        return inUse;
    }

    /** Lets go of the pack last asked about, which Iris may have dropped. */
    private void forgetPack() {
        askedPack = null;
        askedDeclares = false;
    }

    /**
     * Whether the shader pack drawing the world declares Luminel's contract: its properties name Luminel's texture
     * ({@code customTexture.luminelLights = luminel:lights}), so it lights its world with Luminel's lights itself.
     * Asked only while {@link #shaderPackInUse()}; false without Iris and when Iris's classes could not be read.
     */
    public boolean packDeclaresContract() {
        if (resourceClass == null) {
            return false;
        }
        try {
            Object pack = ((Optional<?>) currentPack.invoke(null)).orElse(null);
            if (pack != askedPack) {
                boolean declares = pack != null && namesLightsTexture(pack);
                askedPack = pack;
                askedDeclares = declares;
            }
            return askedDeclares;
        } catch (ReflectiveOperationException | RuntimeException e) {
            resourceClass = null;
            forgetPack();
            Luminel.LOGGER.warn("Iris's shader packs could not be read; no pack is taken to draw Luminel's lights"
                + " itself from now on", e);
            return false;
        }
    }

    /** Whether a pack's custom textures name Luminel's texture under the sampler the contract gives it. */
    private boolean namesLightsTexture(Object pack) throws ReflectiveOperationException {
        Object texture = ((Map<?, ?>) customTextures.invoke(pack)).get(SAMPLER);
        return resourceClass.isInstance(texture)
            && TEXTURE_NAMESPACE.equals(textureNamespace.invoke(texture))
            && TEXTURE_PATH.equals(texturePath.invoke(texture));
    }
}
