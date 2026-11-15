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
 * @param backend which backend draws when more than one could: "auto" for this version's own order of preference, or a
 *                backend's id ("depth" for Luminel's own renderer, "veil" for Veil's lights on Minecraft 1.21.1) to
 *                put that one first; another still draws while the one named cannot
 */
public record ClientConfig(String backend) {
    /** The setting that leaves the pick to this version's own order of preference. */
    public static final String AUTO = "auto";
    /** The settings when the file says nothing. */
    public static final ClientConfig DEFAULTS = new ClientConfig(AUTO);
    /** The file's name in the game's config folder. */
    private static final String FILE = Luminel.MOD_ID + ".json";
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
        JsonElement backend = json.get("backend");
        if (backend == null) {
            return DEFAULTS;
        }
        try {
            return new ClientConfig(backend.getAsString().trim().toLowerCase(Locale.ROOT));
        } catch (RuntimeException notUnderstood) {
            Luminel.LOGGER.warn("Luminel could not read backend in {}, so takes its default, {}", FILE, AUTO);
            return DEFAULTS;
        }
    }

    private static JsonObject json(ClientConfig config) {
        JsonObject json = new JsonObject();
        json.addProperty("backend", config.backend());
        return json;
    }
}
