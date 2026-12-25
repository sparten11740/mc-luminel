package dev.luminel.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import dev.luminel.LuminelClient;
import dev.luminel.render.LightBlocks;
import dev.luminel.render.LightDetail;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;

/** The settings the settings screen shows, in order: one more takes an entry here and its texts in en_us.json. */
public final class Settings {
    /** The numbers of lights the slider stops at, up to the renderer's own cap, finer where each costs the most. */
    private static final List<Integer> LIGHT_STEPS = List.of(8, 16, 24, 32, 48, 64, 96, 128, 192);

    /** Every pixel last, so a click past "auto" never picks the slowest first. */
    private static final List<LightDetail> DETAILS = List.of(LightDetail.AUTO, LightDetail.HALF, LightDetail.THIRD,
        LightDetail.QUARTER, LightDetail.FULL);

    static final Setting<LightDetail> LIGHT_DETAIL = new Setting<>(ClientConfig.LIGHT_DETAIL, false,
        ClientConfig.DEFAULTS.lightDetail(), client -> DETAILS, client -> client.depthLights().lightDetail(),
        (client, detail) -> client.depthLights().lightDetail(detail), Settings::detailLabel,
        detail -> new JsonPrimitive(detail.word())).forOursOnly();
    static final Setting<Integer> MAX_LIGHTS = new Setting<>(ClientConfig.MAX_LIGHTS, true,
        ClientConfig.DEFAULTS.maxLights(), client -> lightSteps(mostLights(client), LightBlocks.MAX_LIGHTS),
        Settings::mostLights, LuminelClient::maxLights, Settings::lightsLabel, ClientConfig::maxLightsJson);
    static final Setting<Boolean> SHADOWS = Setting.toggle(ClientConfig.SHADOWS, ClientConfig.DEFAULTS.shadows(),
        LuminelClient::shadows, LuminelClient::shadows);
    static final Setting<Boolean> TRANSLUCENTS = Setting.toggle(ClientConfig.TRANSLUCENTS,
        ClientConfig.DEFAULTS.translucents(), client -> client.depthLights().translucents(),
        (client, on) -> client.depthLights().translucents(on)).forOursOnly();
    static final Setting<Boolean> BEAMS = Setting.toggle(ClientConfig.BEAMS, ClientConfig.DEFAULTS.beams(),
        client -> client.depthLights().beams(), (client, on) -> client.depthLights().beams(on)).forOursOnly();
    static final Setting<Boolean> UNDER_SHADER_PACKS = Setting.toggle(ClientConfig.UNDER_SHADER_PACKS,
        ClientConfig.DEFAULTS.drawUnderShaderPacks(), client -> client.selector().drawsUnderShaderPacks(),
        (client, on) -> client.selector().drawUnderShaderPacks(on));
    static final Setting<Boolean> FULL_BRIGHT = Setting.toggle(ClientConfig.FULL_BRIGHT,
        ClientConfig.DEFAULTS.fullBright(), client -> client.depthLights().fullBright(),
        (client, on) -> client.depthLights().fullBright(on)).forOursOnly();
    static final Setting<Boolean> DEBUG_LINE = Setting.toggle(ClientConfig.DEBUG_LINE,
        ClientConfig.DEFAULTS.debugLine(), LuminelClient::debugLine, LuminelClient::debugLine);
    static final Setting<String> BACKEND = new Setting<>(ClientConfig.BACKEND, false, ClientConfig.DEFAULTS.backend(),
        client -> renderers(client.selector().choices()), Settings::renderer,
        (client, id) -> client.selector().prefer(id), Settings::rendererLabel, JsonPrimitive::new);

    /** The screen's groups, top to bottom. */
    static final List<Group> GROUPS = List.of(
        new Group("performance", List.of(LIGHT_DETAIL, MAX_LIGHTS, SHADOWS, TRANSLUCENTS, BEAMS)),
        new Group("display", List.of(UNDER_SHADER_PACKS, FULL_BRIGHT, DEBUG_LINE, BACKEND)));

    private Settings() {
    }

    /** Settings under one header, which the language file names under {@link #key}. */
    record Group(String name, List<Setting<?>> settings) {
        String key() {
            return Setting.TEXTS + name;
        }
    }

    /** Every setting, in the screen's order. */
    static List<Setting<?>> all() {
        return GROUPS.stream().<Setting<?>>flatMap(group -> group.settings().stream()).toList();
    }

    /** Has the client go by every default, without keeping them. */
    static void applyDefaults(LuminelClient client) {
        all().forEach(setting -> setting.applyDefault(client));
    }

    /** Every setting's default as the file keeps it, by its name there. */
    static Map<String, JsonElement> defaults() {
        return all().stream().collect(Collectors.toMap(Setting::name, Setting::defaultJson));
    }

    /**
     * The numbers the slider offers, from the fewest: the steps below the renderer's cap, the number set now, as the
     * file may hold any, and last as many as the renderer takes.
     */
    static List<Integer> lightSteps(int now, int cap) {
        List<Integer> steps = new ArrayList<>(LIGHT_STEPS);
        steps.add(now);
        return Stream.concat(steps.stream().filter(step -> step < cap), Stream.of(ClientConfig.BACKENDS_CAP))
            .distinct().sorted().toList();
    }

    /** The most lights drawn as set now, a number no lower than the renderer's cap being as many as it takes. */
    private static int mostLights(LuminelClient client) {
        return client.maxLights() < LightBlocks.MAX_LIGHTS ? client.maxLights() : ClientConfig.BACKENDS_CAP;
    }

    private static Component detailLabel(LightDetail detail) {
        return Component.translatable(LIGHT_DETAIL.key() + "." + detail.word());
    }

    private static Component lightsLabel(int most) {
        return most == ClientConfig.BACKENDS_CAP
            ? Component.translatable(MAX_LIGHTS.key() + "." + ClientConfig.AUTO, LightBlocks.MAX_LIGHTS)
            : Component.literal(Integer.toString(most));
    }

    /**
     * The renderers offered, given the ids this game has with "none" last: "auto" first, and a lone renderer left out,
     * as it is what "auto" picks.
     */
    static List<String> renderers(List<String> ids) {
        List<String> told = ids.size() > 2 ? ids : ids.subList(ids.size() - 1, ids.size());
        return Stream.concat(Stream.of(ClientConfig.AUTO), told.stream()).toList();
    }

    private static String renderer(LuminelClient client) {
        String chosen = client.selector().chosen();
        return chosen == null ? ClientConfig.AUTO : chosen;
    }

    static Component rendererLabel(String id) {
        return Component.translatable(BACKEND.key() + "." + id);
    }
}
