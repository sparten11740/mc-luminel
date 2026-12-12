package dev.luminel.render;

import dev.luminel.Luminel;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Properties;
import net.minecraft.resources.ResourceLocation;

/** A pack can replace a fill, its whole shader or their shared imports independently. Only share stock shaders. */
final class StockShaders {
    private StockShaders() {
    }

    /** Opens the file selected by the active resource packs. */
    @FunctionalInterface
    interface Source {
        InputStream open(ResourceLocation name) throws IOException;
    }

    /** Check the effective resources against the files shipped in this build, falling back on any uncertainty. */
    static boolean match(Source source) {
        try (InputStream manifest = StockShaders.class.getResourceAsStream("shaders.properties")) {
            if (manifest == null) {
                return false;
            }
            Properties files = new Properties();
            files.load(manifest);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String file : files.stringPropertyNames()) {
                ResourceLocation name = ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, file);
                if (!files.getProperty(file).equals(hash(source, name, digest))) {
                    return false;
                }
            }
            return !files.isEmpty();
        } catch (IOException | NoSuchAlgorithmException | RuntimeException unavailable) {
            return false;
        }
    }

    private static String hash(Source source, ResourceLocation name, MessageDigest digest) throws IOException {
        try (InputStream input = source.open(name)) {
            return HexFormat.of().formatHex(digest.digest(input.readAllBytes()));
        }
    }
}
