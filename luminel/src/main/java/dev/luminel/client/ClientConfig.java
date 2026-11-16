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
 * is missing or cannot be read falls back to its default, and one the file holds that is no longer a setting (as
 * {@code surfaceColour}, the surface term an earlier version tried) is passed over, so an older or hand-edited file
 * still loads.
 *
 * @param backend              which backend draws when more than one could: "auto" for this version's own order of
 *                             preference, a backend's id ("depth" for Luminel's own renderer, "veil" for Veil's
 *                             lights on Minecraft 1.21.1) to put that one first, another still drawing while the one
 *                             named cannot, or "none" to draw nothing, as {@code /luminel backend none} does
 * @param drawUnderShaderPacks whether the lights are drawn while an Iris shader pack draws the world: false by default,
 *                             as they can only go over the pack's finished picture, without its grading, bloom, fog
 *                             and shadows, so every backend stands down under a pack and mods keep their own
 *                             fallbacks; true draws them over the pack's picture all the same
 * @param shadows              whether solid blocks stop the lights of the groups that ask, where the backend drawing
 *                             can: true by default, as light through walls is wrong; false lets every light pass
 *                             walls to its reach, for a player who would rather spare the frame what shadows cost
 */
public record ClientConfig(String backend, boolean drawUnderShaderPacks, boolean shadows) {
    /** The setting that leaves the pick to this version's own order of preference. */
    public static final String AUTO = "auto";
    /** The settings when the file says nothing. */
    public static final ClientConfig DEFAULTS = new ClientConfig(AUTO, false, true);
    /** The file's name in the game's config folder. */
    private static final String FILE = Luminel.MOD_ID + ".json";
    /** The settings' names in the file. */
    private static final String BACKEND = "backend";
    private static final String UNDER_SHADER_PACKS = "drawUnderShaderPacks";
    private static final String SHADOWS = "shadows";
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

    /** Settings from the file's JSON, each falling back to its default on its own; anything else it holds is passed
     * over. */
    static ClientConfig read(JsonObject json) {
        return new ClientConfig(backend(json.get(BACKEND)),
            truth(json.get(UNDER_SHADER_PACKS), UNDER_SHADER_PACKS, DEFAULTS.drawUnderShaderPacks()),
            truth(json.get(SHADOWS), SHADOWS, DEFAULTS.shadows()));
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

    /** A setting of true or false as the file gives it under that name, or its default when missing or neither. */
    private static boolean truth(JsonElement value, String name, boolean byDefault) {
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
            return value.getAsBoolean();
        }
        if (value != null) {
            Luminel.LOGGER.warn("Luminel could not read {} in {}, so takes its default, {}", name, FILE, byDefault);
        }
        return byDefault;
    }

    private static JsonObject json(ClientConfig config) {
        JsonObject json = new JsonObject();
        json.addProperty(BACKEND, config.backend());
        json.addProperty(UNDER_SHADER_PACKS, config.drawUnderShaderPacks());
        json.addProperty(SHADOWS, config.shadows());
        return json;
    }
}
