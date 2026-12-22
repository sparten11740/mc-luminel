package dev.luminel.client;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import dev.luminel.LuminelClient;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Luminel's settings ({@link Settings}) as a page of the game's options. A choice is seen at once and kept in
 * config/luminel.json as soon as the player lets go of the mouse, so a slider writes once; one a command made shows
 * here too, but is kept only once changed here.
 */
public final class SettingsScreen extends OptionsPage {
    private final LuminelClient client;
    /** The options shown for the settings only our own renderer goes by. */
    private final Map<OptionInstance<?>, Setting<?>> oursOnly = new HashMap<>();
    /** The choices the file has yet to take, by their names there, and whether one is newer than the last try. */
    private final Map<String, JsonElement> unsaved = new HashMap<>();
    private boolean changed;
    /** What became of the last try, as the notice tells the player. */
    private ClientConfig.Saved told = ClientConfig.Saved.KEPT;
    /** Whether the settings only our own renderer goes by are greyed out. */
    private boolean greyed;

    /** The screen, going back to {@code from}, or to the game for null. */
    public SettingsScreen(LuminelClient client, Screen from) {
        super(from, text("title"));
        this.client = client;
    }

    @Override
    protected void addOptions() {
        oursOnly.clear();
        for (Settings.Group group : Settings.GROUPS) {
            List<OptionInstance<?>> options = new ArrayList<>();
            group.settings().forEach(setting -> options.add(option(setting)));
            addSection(Component.translatable(group.key()), options);
        }
        grey(client.drawnByOthers());
    }

    /** A setting as an option, noted where only our own renderer goes by it. */
    private <T> OptionInstance<Integer> option(Setting<T> setting) {
        OptionInstance<Integer> option = optionOf(setting);
        if (setting.oursOnly()) {
            oursOnly.put(option, setting);
        }
        return option;
    }

    /** A setting as the game's options show one, its value the place of a choice among those offered. */
    private <T> OptionInstance<Integer> optionOf(Setting<T> setting) {
        List<T> offered = setting.offered(client);
        int now = offered.indexOf(setting.now().apply(client));
        OptionInstance.TooltipSupplier<Integer> tooltip =
            OptionInstance.cachedConstantTooltip(Component.translatable(setting.tooltip()));
        if (setting.slider()) {
            return new OptionInstance<>(setting.key(), tooltip,
                (caption, at) -> Options.genericValueLabel(caption, setting.label().apply(offered.get(at))),
                new OptionInstance.IntRange(0, offered.size() - 1), now,
                at -> choose(setting, offered.get(at)));
        }
        return new OptionInstance<>(setting.key(), tooltip, (caption, at) -> setting.label().apply(offered.get(at)),
            new OptionInstance.Enum<>(IntStream.range(0, offered.size()).boxed().toList(), Codec.INT), now,
            at -> choose(setting, offered.get(at)));
    }

    private <T> void choose(Setting<T> setting, T choice) {
        setting.apply().accept(client, choice);
        unsaved.put(setting.name(), setting.json().apply(choice));
        changed = true;
    }

    /** Hands the file every choice it has not taken, and tells the player where it does not take them. */
    private void save() {
        changed = false;
        ClientConfig.Saved saved = client.keep(unsaved);
        if (saved == ClientConfig.Saved.KEPT) {
            unsaved.clear();
        }
        tell(saved);
    }

    private void tell(ClientConfig.Saved saved) {
        if (saved == told) {
            return;
        }
        told = saved;
        showNotice(switch (saved) {
            case KEPT -> null;
            case BROKEN_FILE -> text("brokenFile").withStyle(ChatFormatting.YELLOW);
            case NOT_WRITTEN -> text("notWritten").withStyle(ChatFormatting.YELLOW);
        });
    }

    /** Greys out what does nothing while our own renderer does not draw, saying so, or puts it back. */
    private void grey(boolean out) {
        greyed = out;
        for (Map.Entry<OptionInstance<?>, Setting<?>> shown : oursOnly.entrySet()) {
            AbstractWidget widget = widgetOf(shown.getKey());
            String tooltip = shown.getValue().tooltip();
            widget.active = !out;
            widget.setTooltip(Tooltip.create(out ? text("oursOnly") : Component.translatable(tooltip)));
        }
    }

    /** Puts the defaults back and opens the screen anew, showing them. */
    @Override
    protected void reset() {
        Settings.applyDefaults(client);
        unsaved.putAll(Settings.defaults());
        save();
        SettingsScreen anew = new SettingsScreen(client, lastScreen);
        anew.unsaved.putAll(unsaved);
        show(anew);
        anew.tell(told);
    }

    @Override
    protected Component resetLabel() {
        return text("reset");
    }

    @Override
    public void tick() {
        super.tick();
        client.tickPaused();
        if (changed && !isDragging()) {
            save();
        }
        if (greyed != client.drawnByOthers()) {
            grey(!greyed);
        }
    }

    @Override
    public void removed() {
        if (changed) {
            save();
        }
        super.removed();
    }

    private static MutableComponent text(String name) {
        return Component.translatable(Setting.TEXTS + name);
    }
}
