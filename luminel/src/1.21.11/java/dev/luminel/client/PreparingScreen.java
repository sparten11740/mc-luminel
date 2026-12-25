//? if <26.1 {
package dev.luminel.client;

import dev.luminel.render.LatePipelines;
import dev.luminel.render.Preparing;
import dev.luminel.render.ShaderStage;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/**
 * Shown while the shaders a change of settings asks for compile, a program a frame, over the screen it was made on,
 * which it goes back to by itself. Escape goes back at once; the rest then compiles as frames need it.
 */
public final class PreparingScreen extends Screen {
    private static final int BAR_WIDE = 200;
    private static final int BAR_HIGH = 9;
    private static final int LINE = 12;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFA0A0A0;
    private static final int DARK = 0xFF808080;
    /** The least the rest must take, by the time of one program, for the screen to open. */
    private static final long WORTH_NANOS = TimeUnit.SECONDS.toNanos(1);

    /** Whether the player has left the screen, which holds until nothing is missing. */
    private static boolean left;

    private final Screen from;
    private int frames;

    private PreparingScreen(Screen from) {
        super(Component.translatable(Preparing.TEXTS + "title"));
        this.from = from;
    }

    /** Each client tick: compiles one of the shaders the settings now ask for, on this screen if the rest take long. */
    public static void tick(Minecraft game) {
        int missing = LatePipelines.missing();
        left &= missing > 0;
        if (left || missing == 0 || game.getOverlay() != null || game.screen instanceof PreparingScreen) {
            return;
        }
        long started = System.nanoTime();
        LatePipelines.build();
        if ((System.nanoTime() - started) * (missing - 1) > WORTH_NANOS) {
            Preparing.begin(Collections.nCopies(missing, ShaderStage.ITEMS));
            Preparing.compiled(ShaderStage.ITEMS);
            game.setScreen(new PreparingScreen(game.screen));
        }
    }

    @Override
    public void tick() {
        if (LatePipelines.missing() == 0) {
            minecraft.setScreen(from);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        // The first frame shows the screen before the driver holds one; a reload of the game's resources builds them.
        if (frames++ > 0 && LatePipelines.missing() > 0 && minecraft.getOverlay() == null) {
            LatePipelines.build();
        }
        int middle = height / 2;
        int x = (width - BAR_WIDE) / 2;
        int full = (int) ((BAR_WIDE - 4) * Preparing.share());
        line(graphics, title.getString(), middle - 4 * LINE, WHITE);
        line(graphics, Preparing.stage(PreparingScreen::text), middle - LINE - LINE / 2, WHITE);
        graphics.renderOutline(x, middle, BAR_WIDE, BAR_HIGH, WHITE);
        graphics.fill(x + 2, middle + 2, x + 2 + full, middle + BAR_HIGH - 2, WHITE);
        int under = middle + BAR_HIGH + LINE;
        String note = text("setting");
        for (String part : Preparing.lines(note, font.width(note) < width - 2 * LINE)) {
            line(graphics, part, under, GRAY);
            under += LINE;
        }
        line(graphics, Preparing.line(PreparingScreen::text), under + 2, DARK);
        line(graphics, text("escape"), under + 3 * LINE, GRAY);
    }

    private static String text(String key, Object... with) {
        return I18n.get(Preparing.TEXTS + key, with);
    }

    private void line(GuiGraphics graphics, String text, int y, int color) {
        graphics.drawCenteredString(font, text, width / 2, y, color);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(from);
    }

    /** Left for good, also where the game shows another screen instead, as when the player dies. */
    @Override
    public void removed() {
        left = true;
        Preparing.end();
    }
}
//?}
