package dev.luminel.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.luminel.Luminel;
import dev.luminel.render.LightDetail;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * The player's settings in config/luminel.json, written with its defaults on first start and read once as the game
 * starts, so a hand edit takes a restart; the settings screen and {@code /luminel debugline} write what they change
 * ({@link Setting}). A setting missing or unreadable falls back to its default, and a key that is no setting is passed
 * over, so an older or hand-edited file still loads.
 *
 * @param backend              "auto" for this version's order of preference, a backend's id ("depth", "veil") to put
 *                             it first, or "none" to draw nothing
 * @param drawUnderShaderPacks whether lights are drawn over an Iris pack's finished picture, without its grading,
 *                             bloom, fog and shadows; false by default, so mods keep their own fallbacks
 * @param shadows              whether solid blocks stop the lights that ask; true by default
 * @param translucents         whether a second pass lights water, glass and ice; true by default
 * @param beams                whether spot lights' beams show in the air where a mod asks for it; true by default
 * @param maxLights            the most lights drawn at once, from 1; "auto" in the file ({@link #BACKENDS_CAP} here)
 *                             for as many as the backend takes
 * @param lightDetail          how many pixels our renderer works the lights out at: "auto" by the window's size,
 *                             "full", "half", "third" or "quarter"; "auto" by default. A file without it is read by
 *                             the setting it replaced, halfResolution: "auto", "on" for "half" or "off" for "full"
 * @param fullBright           whether our renderer leaves art a mod marks full-bright as drawn; true by default
 * @param debugLine            whether the debug screen shows Luminel's line; true by default
 */
public record ClientConfig(String backend, boolean drawUnderShaderPacks, boolean shadows, boolean translucents,
    boolean beams, int maxLights, LightDetail lightDetail, boolean fullBright, boolean debugLine) {
    /** The setting that leaves the pick to this version's own order of preference, or the cap to the backend. */
    public static final String AUTO = "auto";
    /** The most lights drawn at once when the file says "auto": as many as the backend takes. */
    public static final int BACKENDS_CAP = Integer.MAX_VALUE;
    /** The settings when the file says nothing. */
    public static final ClientConfig DEFAULTS = new ClientConfig(AUTO, false, true, true, true, BACKENDS_CAP,
        LightDetail.AUTO, true, true);
    /** The file's name in the game's config folder. */
    static final String FILE = Luminel.MOD_ID + ".json";
    /** The settings' names in the file. */
    static final String BACKEND = "backend";
    static final String UNDER_SHADER_PACKS = "drawUnderShaderPacks";
    static final String SHADOWS = "shadows";
    static final String TRANSLUCENTS = "translucents";
    static final String BEAMS = "beams";
    static final String MAX_LIGHTS = "maxLights";
    static final String LIGHT_DETAIL = "lightDetail";
    /** What {@link #LIGHT_DETAIL} replaced, still read where a file lacks that. */
    private static final String HALF_RESOLUTION = "halfResolution";
    static final String FULL_BRIGHT = "fullBright";
    static final String DEBUG_LINE = "debugLine";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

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

    /**
     * Writes settings by their names into the file in the config folder given, keeping the rest as the file has it, or
     * the defaults where there is no file. A file that is no JSON object is left alone, so a hand edit gone wrong is
     * not lost, and the file is replaced whole by a written copy, so a write cut short leaves the old one.
     */
    public static void save(Path folder, Map<String, JsonElement> settings) throws IOException {
        Path file = folder.resolve(FILE);
        JsonObject json;
        if (Files.exists(file)) {
            JsonElement read;
            try {
                read = JsonParser.parseString(Files.readString(file));
            } catch (JsonParseException notJson) {
                throw new BrokenFile(file + " is no JSON", notJson);
            }
            if (!read.isJsonObject()) {
                throw new BrokenFile(file + " holds no JSON object", null);
            }
            json = read.getAsJsonObject();
        } else {
            Files.createDirectories(folder);
            json = json(DEFAULTS);
        }
        settings.forEach(json::add);
        Path copy = folder.resolve(FILE + ".tmp");
        try {
            Files.writeString(copy, GSON.toJson(json) + "\n");
            replace(file, copy);
        } finally {
            Files.deleteIfExists(copy);
        }
    }

    private static void replace(Path file, Path copy) throws IOException {
        try {
            Files.move(copy, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException notHere) {
            Files.move(copy, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** What became of settings handed to the file: kept, or lasting only until a restart, and why. */
    public enum Saved {
        KEPT, BROKEN_FILE, NOT_WRITTEN
    }

    /** The file holds no JSON object, so it is the player's to mend. */
    public static final class BrokenFile extends IOException {
        private static final long serialVersionUID = 1L;

        private BrokenFile(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** The id of the backend the settings put first, or null to keep this version's own order. */
    public String preferredBackend() {
        return AUTO.equals(backend) ? null : backend;
    }

    /** Settings from the file's JSON, each falling back to its default on its own. */
    static ClientConfig read(JsonObject json) {
        return new ClientConfig(backend(json.get(BACKEND)),
            truth(json.get(UNDER_SHADER_PACKS), UNDER_SHADER_PACKS, DEFAULTS.drawUnderShaderPacks()),
            truth(json.get(SHADOWS), SHADOWS, DEFAULTS.shadows()),
            truth(json.get(TRANSLUCENTS), TRANSLUCENTS, DEFAULTS.translucents()),
            truth(json.get(BEAMS), BEAMS, DEFAULTS.beams()), maxLights(json.get(MAX_LIGHTS)),
            lightDetail(json),
            truth(json.get(FULL_BRIGHT), FULL_BRIGHT, DEFAULTS.fullBright()),
            truth(json.get(DEBUG_LINE), DEBUG_LINE, DEFAULTS.debugLine()));
    }

    /** The most lights drawn as the file gives it: "auto", or a whole number from 1; else its default, "auto". */
    private static int maxLights(JsonElement value) {
        if (value == null || value.isJsonPrimitive() && AUTO.equalsIgnoreCase(value.getAsString().trim())) {
            return BACKENDS_CAP;
        }
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            double most = value.getAsDouble();
            if (most >= 1 && most == Math.rint(most)) {
                return (int) Math.min(most, BACKENDS_CAP);
            }
        }
        Luminel.LOGGER.warn("Luminel could not read {} in {}, so takes its default, {}", MAX_LIGHTS, FILE, AUTO);
        return BACKENDS_CAP;
    }

    /** The light detail as the file gives it, by the setting it replaced where only that is there; else its default. */
    private static LightDetail lightDetail(JsonObject json) {
        if (json.has(LIGHT_DETAIL)) {
            return named(json.get(LIGHT_DETAIL), LIGHT_DETAIL, LightDetail::named);
        }
        return json.has(HALF_RESOLUTION)
            ? named(json.get(HALF_RESOLUTION), HALF_RESOLUTION, LightDetail::ofHalfWord) : DEFAULTS.lightDetail();
    }

    /** The detail a setting's word names, or the default when it is no such word. */
    private static LightDetail named(JsonElement value, String name, Function<String, Optional<LightDetail>> words) {
        Optional<LightDetail> given = value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
            ? words.apply(value.getAsString()) : Optional.empty();
        if (given.isEmpty()) {
            Luminel.LOGGER.warn("Luminel could not read {} in {}, so takes its default, {}", name, FILE, AUTO);
        }
        return given.orElse(DEFAULTS.lightDetail());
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

    /** The most lights drawn as the file gives it. */
    static JsonElement maxLightsJson(int most) {
        return most == BACKENDS_CAP ? new JsonPrimitive(AUTO) : new JsonPrimitive(most);
    }

    private static JsonObject json(ClientConfig config) {
        JsonObject json = new JsonObject();
        json.addProperty(BACKEND, config.backend());
        json.addProperty(UNDER_SHADER_PACKS, config.drawUnderShaderPacks());
        json.addProperty(SHADOWS, config.shadows());
        json.addProperty(TRANSLUCENTS, config.translucents());
        json.addProperty(BEAMS, config.beams());
        json.add(MAX_LIGHTS, maxLightsJson(config.maxLights()));
        json.addProperty(LIGHT_DETAIL, config.lightDetail().word());
        json.addProperty(FULL_BRIGHT, config.fullBright());
        json.addProperty(DEBUG_LINE, config.debugLine());
        return json;
    }
}
