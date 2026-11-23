package dev.luminel.packs;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Luminel for Shader Packs' id, log and start: as a client starts it writes a patched copy of each shader pack it knows
 * beside the original ({@link PackCopies}), for the player to pick in Iris's list; without Luminel and Iris both
 * installed it does nothing.
 */
public final class LuminelPacks {
    /** The mod id, by which the loaders know it. */
    public static final String MOD_ID = "luminel_packs";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    /** The ids of the mods it serves: Luminel, whose lights the copies draw, and Iris, which runs them. */
    private static final String LUMINEL = "luminel";
    private static final String IRIS = "iris";
    /** The folder in the game's folder where Iris keeps the shader packs, and the copies are written. */
    private static final String SHADERPACKS = "shaderpacks";
    /** Luminel's shader-pack include, which the build copies beside this class from Luminel's own resources. */
    private static final String INCLUDE = "luminel.glsl";

    private LuminelPacks() {
    }

    /**
     * Brings every copy up to date where Luminel and Iris are installed; whether Iris must load its selected pack
     * again, it being a copy written only now.
     */
    public static boolean start(Path gameDir, Path configDir, Predicate<String> installed) {
        if (!installed.test(LUMINEL) || !installed.test(IRIS)) {
            LOGGER.info("Luminel for Shader Packs started, and does nothing: it writes shader packs for Luminel and "
                + "Iris, which are not both installed");
            return false;
        }
        LOGGER.info("Luminel for Shader Packs started");
        List<String> written = new PackCopies(PackPatch.applied(), include(), LOGGER::info)
            .update(gameDir.resolve(SHADERPACKS));
        return !written.isEmpty() && IrisReload.selectsAnyOf(configDir, written);
    }

    /** Has Iris load its pack again, on the render thread, once the copies it reads are written. */
    public static void reloadIris() {
        IrisReload.reload();
    }

    /** Luminel's include, as this jar carries it; missing, the jar is faulty. */
    private static byte[] include() {
        try (InputStream in = LuminelPacks.class.getResourceAsStream(INCLUDE)) {
            if (in == null) {
                throw new IllegalStateException("the jar lacks Luminel's include, " + INCLUDE);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("could not read Luminel's include", e);
        }
    }
}
