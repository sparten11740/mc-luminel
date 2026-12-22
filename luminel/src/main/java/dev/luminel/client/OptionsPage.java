package dev.luminel.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
//? if >=1.21.1
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.StringWidget;
//? if >=1.21.1
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
//? if >=1.21.1 {
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
//?} else
/*import net.minecraft.client.gui.screens.OptionsSubScreen;*/
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * A page of the game's options, as each Minecraft version builds one: options two a row under headers, with buttons to
 * reset them and to go back. Over a world it leaves out the game's blur, and its shade but behind the title and the
 * buttons, so the player sees what a choice does. All that differs between the versions' option screens is here.
 */
abstract class OptionsPage extends OptionsSubScreen {
    //? if <1.21.11 {
    /*/^* A header's height, its text in the middle: past the row's, so the text lies near the options below. ^/
    static final int HEADER_HEIGHT = 30;
    *///?}
    /** Where the notice's top lies, clear of the title, in pixels of the interface. */
    //? if >=1.21.1 {
    private static final int NOTICE_TOP = 22;
    //?} else {
    /*private static final int NOTICE_TOP = 8;
    /^* The title's top, the list's distance from the screen's top and bottom, a row's height, and the buttons' size. ^/
    private static final int TITLE_TOP = 20;
    private static final int LIST_MARGIN = 32;
    private static final int ROW_HEIGHT = 25;
    private static final int BUTTON_WIDTH = 150;
    private static final int BUTTON_HEIGHT = 20;
    private static final int WHITE = 0xFFFFFF;
    private static final int SHADE = 0x80000000;

    private OptionRows list;
    *///?}
    /** A line for the player by the title; null while there is none. */
    private StringWidget notice;

    OptionsPage(Screen from, Component title) {
        super(from, Minecraft.getInstance().options, title);
    }

    /** Opens a screen, or goes back to the game for null. */
    public static void show(Screen screen) {
        //? if >=26.2 {
        /*Minecraft.getInstance().gui.setScreen(screen);
        *///?} else
        Minecraft.getInstance().setScreen(screen);
    }

    /** Adds the page's sections, in order ({@link #addSection}). */
    protected abstract void addOptions();

    /** Puts the options back to their defaults, as the button {@link #resetLabel} names does. */
    protected abstract void reset();

    protected abstract Component resetLabel();

    /** Adds a header with options below it, two a row. */
    final void addSection(Component header, List<OptionInstance<?>> options) {
        //? if >=1.21.11 || <1.21.1 {
        list.addHeader(header);
        //?} else
        /*list.addSmall(new StringWidget(list.getRowWidth(), HEADER_HEIGHT, header, font).alignLeft(), null);*/
        list.addSmall(options.toArray(OptionInstance<?>[]::new));
    }

    /** Shows a line for the player by the title from now on, or none for null. */
    final void showNotice(Component text) {
        if (notice != null) {
            removeWidget(notice);
            notice = null;
        }
        if (text != null) {
            notice = addRenderableWidget(new StringWidget(text, font));
            placeNotice();
        }
    }

    /** The widget on the page showing an option. */
    final AbstractWidget widgetOf(OptionInstance<?> option) {
        return list.findOption(option);
    }

    private void placeNotice() {
        notice.setPosition((width - notice.getWidth()) / 2, NOTICE_TOP);
    }

    //? if >=1.21.1 {
    @Override
    protected void addContents() {
        list = layout.addToContents(new ClearList());
        addOptions();
    }

    @Override
    protected void addFooter() {
        LinearLayout buttons = layout.addToFooter(LinearLayout.horizontal().spacing(8));
        buttons.addChild(Button.builder(resetLabel(), button -> reset()).build());
        buttons.addChild(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).build());
    }

    @Override
    protected void repositionElements() {
        super.repositionElements();
        if (notice != null) {
            placeNotice();
        }
    }

    /** The game's list of options, without its shade over a world. */
    private final class ClearList extends OptionsList {
        ClearList() {
            super(OptionsPage.this.minecraft, OptionsPage.this.width, OptionsPage.this);
        }

        @Override
        //? if >=26.1 {
        /*protected void extractListBackground(GuiGraphicsExtractor graphics) {
            if (minecraft.level == null) {
                super.extractListBackground(graphics);
            }
        }
        *///?} else {
        protected void renderListBackground(GuiGraphics graphics) {
            if (minecraft.level == null) {
                super.renderListBackground(graphics);
            }
        }
        //?}
    }
    //?} else {
    /*@Override
    protected void init() {
        list = new OptionRows(minecraft, width, height, LIST_MARGIN, height - LIST_MARGIN, ROW_HEIGHT);
        addOptions();
        addWidget(list);
        int top = height - 27;
        addRenderableWidget(Button.builder(resetLabel(), button -> reset())
            .bounds(width / 2 - BUTTON_WIDTH - 4, top, BUTTON_WIDTH, BUTTON_HEIGHT).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
            .bounds(width / 2 + 4, top, BUTTON_WIDTH, BUTTON_HEIGHT).build());
        if (notice != null) {
            addRenderableWidget(notice);
            placeNotice();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (minecraft.level == null) {
            renderBackground(graphics);
        } else {
            graphics.fill(0, 0, width, LIST_MARGIN, SHADE);
            graphics.fill(0, height - LIST_MARGIN, width, height, SHADE);
        }
        list.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, TITLE_TOP, WHITE);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
    *///?}

    //? if >=26.1 {
    /*@Override
    protected void extractBlurredBackground(GuiGraphicsExtractor graphics) {
        if (minecraft.level == null) {
            super.extractBlurredBackground(graphics);
        }
    }

    @Override
    protected void extractMenuBackground(GuiGraphicsExtractor graphics) {
        if (minecraft.level == null) {
            super.extractMenuBackground(graphics);
        } else {
            extractMenuBackground(graphics, 0, 0, width, layout.getHeaderHeight());
            extractMenuBackground(graphics, 0, height - layout.getFooterHeight(), width, layout.getFooterHeight());
        }
    }
    *///?} else if >=1.21.11 {
    @Override
    protected void renderBlurredBackground(GuiGraphics graphics) {
        if (minecraft.level == null) {
            super.renderBlurredBackground(graphics);
        }
    }
    //?} else if >=1.21.1 {
    /*@Override
    protected void renderBlurredBackground(float partialTick) {
        if (minecraft.level == null) {
            super.renderBlurredBackground(partialTick);
        }
    }
    *///?}
    //? if >=1.21.1 && <26.1 {

    @Override
    protected void renderMenuBackground(GuiGraphics graphics) {
        if (minecraft.level == null) {
            super.renderMenuBackground(graphics);
        } else {
            renderMenuBackground(graphics, 0, 0, width, layout.getHeaderHeight());
            renderMenuBackground(graphics, 0, height - layout.getFooterHeight(), width, layout.getFooterHeight());
        }
    }
    //?}
}
