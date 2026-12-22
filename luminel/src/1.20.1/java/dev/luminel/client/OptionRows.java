package dev.luminel.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

/** 1.20.1's list of options with headers, which its own takes none of; clear over a world. */
final class OptionRows extends ContainerObjectSelectionList<OptionRows.Row> {
    /** A row's and an option's width, and how far the second option starts past the first, as in the game's list. */
    private static final int ROW_WIDTH = 310;
    private static final int OPTION_WIDTH = 150;
    private static final int SECOND = 160;

    private final Map<OptionInstance<?>, AbstractWidget> widgets = new HashMap<>();

    OptionRows(Minecraft minecraft, int width, int height, int top, int bottom, int rowHeight) {
        super(minecraft, width, height, top, bottom, rowHeight);
        centerListVertically = false;
        setRenderBackground(minecraft.level == null);
        setRenderTopAndBottom(minecraft.level == null);
    }

    void addHeader(Component text) {
        addEntry(new Row(List.of(new StringWidget(left(), 0, ROW_WIDTH, OptionsPage.HEADER_HEIGHT, text,
            minecraft.font).alignLeft())));
    }

    void addSmall(OptionInstance<?>... options) {
        for (int first = 0; first < options.length; first += 2) {
            List<AbstractWidget> row = new ArrayList<>();
            row.add(shown(options[first], left()));
            if (first + 1 < options.length) {
                row.add(shown(options[first + 1], left() + SECOND));
            }
            addEntry(new Row(row));
        }
    }

    private AbstractWidget shown(OptionInstance<?> option, int x) {
        AbstractWidget widget = option.createButton(minecraft.options, x, 0, OPTION_WIDTH);
        widgets.put(option, widget);
        return widget;
    }

    /** The widget showing an option. */
    AbstractWidget findOption(OptionInstance<?> option) {
        return widgets.get(option);
    }

    private int left() {
        return (width - ROW_WIDTH) / 2;
    }

    @Override
    public int getRowWidth() {
        return ROW_WIDTH;
    }

    @Override
    protected int getScrollbarPosition() {
        return left() + ROW_WIDTH + 14;
    }

    /** A header, or one or two options side by side. */
    static final class Row extends ContainerObjectSelectionList.Entry<Row> {
        private final List<AbstractWidget> widgets;

        private Row(List<AbstractWidget> widgets) {
            this.widgets = widgets;
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX,
            int mouseY, boolean hovered, float partialTick) {
            for (AbstractWidget widget : widgets) {
                widget.setY(top);
                widget.render(graphics, mouseX, mouseY, partialTick);
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return widgets;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return widgets;
        }
    }
}
