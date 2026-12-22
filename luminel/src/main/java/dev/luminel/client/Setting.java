package dev.luminel.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * A setting players change in the game, on the settings screen: what it offers, how the client takes it and how
 * config/luminel.json keeps it. The language file names it under {@link #key} and explains it under {@link #tooltip}.
 *
 * @param name      its name in config/luminel.json and the language file
 * @param slider    whether it is picked on a slider, in the order of its choices, rather than by clicking through them
 * @param byDefault what the reset puts back
 * @param choices   what a client offers, in order
 * @param now       what the client goes by now, a command's choice included
 * @param apply     has the client go by a choice from the next frame
 * @param label     a choice as the screen shows it
 * @param json      a choice as the file keeps it
 * @param oursOnly  whether only our own renderer goes by it, outside a shader pack
 */
public record Setting<T>(String name, boolean slider, T byDefault, Function<LuminelClient, List<T>> choices,
    Function<LuminelClient, T> now, BiConsumer<LuminelClient, T> apply, Function<T, Component> label,
    Function<T, JsonElement> json, boolean oursOnly) {
    /** Where the language file has the screen's texts. */
    static final String TEXTS = Luminel.MOD_ID + ".settings.";

    /** A setting every renderer goes by. */
    Setting(String name, boolean slider, T byDefault, Function<LuminelClient, List<T>> choices,
        Function<LuminelClient, T> now, BiConsumer<LuminelClient, T> apply, Function<T, Component> label,
        Function<T, JsonElement> json) {
        this(name, slider, byDefault, choices, now, apply, label, json, false);
    }

    /** The same setting where only our own renderer goes by it: the screen greys it out while another draws. */
    Setting<T> forOursOnly() {
        return new Setting<>(name, slider, byDefault, choices, now, apply, label, json, true);
    }

    /** A setting switched on and off. */
    static Setting<Boolean> toggle(String name, boolean byDefault, Function<LuminelClient, Boolean> now,
        BiConsumer<LuminelClient, Boolean> apply) {
        return new Setting<>(name, false, byDefault, client -> List.of(true, false), now, apply,
            on -> on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF, JsonPrimitive::new);
    }

    /** What the client offers, with what it goes by now first where that is none of the choices. */
    List<T> offered(LuminelClient client) {
        List<T> offered = choices.apply(client);
        T current = now.apply(client);
        return offered.contains(current) ? offered : Stream.concat(Stream.of(current), offered.stream()).toList();
    }

    /** Has the client go by a choice and keeps it in the player's file. */
    public ClientConfig.Saved choose(LuminelClient client, T choice) {
        apply.accept(client, choice);
        return client.keep(Map.of(name, json.apply(choice)));
    }

    /** Has the client go by the default, without keeping it. */
    void applyDefault(LuminelClient client) {
        apply.accept(client, byDefault);
    }

    /** The default as the file keeps it. */
    JsonElement defaultJson() {
        return json.apply(byDefault);
    }

    /** The language file's key for its name. */
    String key() {
        return TEXTS + name;
    }

    /** The language file's key for what it does and what it costs or saves. */
    String tooltip() {
        return key() + ".tooltip";
    }
}
