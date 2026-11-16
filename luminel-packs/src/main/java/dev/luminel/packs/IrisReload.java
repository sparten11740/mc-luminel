package dev.luminel.packs;

import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Properties;

/**
 * Has Iris load its shader pack again, through Iris's public API, reached by reflection as Iris is never compiled
 * against. NeoForge may start the game's renderer, where Iris reads the pack it has selected, before it makes any mod
 * (1.21.1's does), so when that pack is a copy written only as this mod was made, Iris read it before it was there
 * (and fell back to none) or read the copy it replaced.
 */
final class IrisReload {
    /** Iris's settings, in the game's config folder, and how they name the pack selected. */
    private static final String SETTINGS = "iris.properties";
    private static final String SELECTED = "shaderPack";
    /** Iris's public API and its settings, the same from Iris 1.8 to 1.11. */
    private static final String API = "net.irisshaders.iris.api.v0.IrisApi";
    private static final String API_CONFIG = "net.irisshaders.iris.api.v0.IrisApiConfig";

    private IrisReload() {
    }

    /** Whether the pack Iris's settings select is one of those named. */
    static boolean selectsAnyOf(Path configDir, Collection<String> packs) {
        Path settings = configDir.resolve(SETTINGS);
        if (!Files.isRegularFile(settings)) {
            return false;
        }
        Properties properties = new Properties();
        try (Reader in = Files.newBufferedReader(settings, StandardCharsets.ISO_8859_1)) {
            properties.load(in);
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
        return packs.contains(properties.getProperty(SELECTED, ""));
    }

    /**
     * Has Iris load its pack again, on the render thread, shaders left on or off as they are: its API applies its
     * settings again, which reloads the pack.
     */
    static void reload() {
        try {
            Class<?> api = Class.forName(API);
            Class<?> settings = Class.forName(API_CONFIG);
            Object config = api.getMethod("getConfig").invoke(api.getMethod("getInstance").invoke(null));
            Object enabled = settings.getMethod("areShadersEnabled").invoke(config);
            settings.getMethod("setShadersEnabledAndApply", boolean.class).invoke(config, enabled);
        } catch (ReflectiveOperationException | LinkageError e) {
            LuminelPacks.LOGGER.warn("Could not have Iris load its shader pack again, which it read before its copy "
                + "was written: press R in game to have it do so", e instanceof InvocationTargetException target
                ? target.getCause() : e);
        }
    }
}
