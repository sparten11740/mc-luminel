package dev.luminel.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luminel.Luminel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * The player's settings for Luminel, the same on every loader: a small JSON file, config/luminel.json, written with
 * its defaults the first time the game starts and read once as it starts, so a change takes a restart. A setting that
 * is missing or cannot be read falls back to its default, so an older or hand-edited file still loads.
 *
 * @param backend       which backend draws when more than one could: "auto" for this version's own order of
 *                      preference, or a backend's id ("depth" for Luminel's own renderer, "veil" for Veil's lights on
 *                      Minecraft 1.21.1) to put that one first; another still draws while the one named cannot
 * @param surfaceColour whether our renderer's light on a strongly coloured surface takes on some of the surface's
 *                      colour (a blue lamp barely showing on red wool), at the cost of a copy of the picture each
 *                      frame; false, the default, keeps every light's own colour on every surface
 */
public record ClientConfig(String backend, boolean surfaceColour) {
    /** The setting that leaves the pick to this version's own order of preference. */
    public static final String AUTO = "auto";
    /** The settings when the file says nothing. */
    public static final ClientConfig DEFAULTS = new ClientConfig(AUTO, false);
    /** The file's name in the game's config folder. */
    private static final String FILE = Luminel.MOD_ID + ".json";
    /** The settings' names in the file. */
    private static final String BACKEND = "backend";
    private static final String SURFACE_COLOUR = "surfaceColour";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Reads the settings from the config folder given, writing the file with its defaults where there is none. */
    public static ClientConfig load(Path folder) {
        Path file = folder.resolve(FILE);
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(folder);
                Files.writeString(file, GSON.toJson(json(DEFAULTS)) + "\n");
            }
            return read(JsonParser.parseString(Files.readString(file)).getAsJsonObject());
        } catch (IOException | RuntimeException e) {
            Luminel.LOGGER.warn("Luminel could not read {}, so it runs by its defaults", file, e);
            return DEFAULTS;
        }
    }

    /** The id of the backend the settings put first, or null to keep this version's own order. */
    public String preferredBackend() {
        return AUTO.equals(backend) ? null : backend;
    }

    /** Settings from the file's JSON, each falling back to its default on its own. */
    static ClientConfig read(JsonObject json) {
        return new ClientConfig(backend(json.get(BACKEND)), surfaceColour(json.get(SURFACE_COLOUR)));
    }

    /** The backend setting as the file gives it, or its default when missing or not a string. */
    private static String backend(JsonElement backend) {
        if (backend == null) {
            return DEFAULTS.backend();
        }
        try {
            return backend.getAsString().trim().toLowerCase(Locale.ROOT);
        } catch (RuntimeException notUnderstood) {
            Luminel.LOGGER.warn("Luminel could not read {} in {}, so takes its default, {}", BACKEND, FILE,
                DEFAULTS.backend());
            return DEFAULTS.backend();
        }
    }

    /** The surface term's setting as the file gives it, or its default when missing or not true or false. */
    private static boolean surfaceColour(JsonElement surfaceColour) {
        if (surfaceColour == null) {
            return DEFAULTS.surfaceColour();
        }
        if (surfaceColour.isJsonPrimitive() && surfaceColour.getAsJsonPrimitive().isBoolean()) {
            return surfaceColour.getAsBoolean();
        }
        Luminel.LOGGER.warn("Luminel could not read {} in {}, so takes its default, {}", SURFACE_COLOUR, FILE,
            DEFAULTS.surfaceColour());
        return DEFAULTS.surfaceColour();
    }

    private static JsonObject json(ClientConfig config) {
        JsonObject json = new JsonObject();
        json.addProperty(BACKEND, config.backend());
        json.addProperty(SURFACE_COLOUR, config.surfaceColour());
        return json;
    }
}
