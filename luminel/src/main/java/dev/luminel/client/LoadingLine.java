package dev.luminel.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.luminel.Luminel;
import dev.luminel.render.Preparing;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceProvider;
//? if >=26.4 {
/*import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
*///?} else
import net.minecraft.client.renderer.texture.DynamicTexture;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else
import net.minecraft.client.gui.GuiGraphics;
//? if >=1.21.11 && <26.4
import net.minecraft.client.renderer.RenderPipelines;
//? if >=1.21.11 {
import net.minecraft.resources.Identifier;
//?} else {
/*import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.resources.ResourceLocation;
*///?}

/**
 * Says round the game's loading bar how far Luminel's shaders have compiled, once that takes a while
 * ({@link Preparing}). The game has no font yet at its first start, so the letters come straight from the picture of
 * its own, ASCII alone.
 */
public final class LoadingLine {
    //? if >=1.21.11 {
    private static final Identifier LETTERS = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "loading_letters");
    private static final Identifier PICTURE = Identifier.withDefaultNamespace("textures/font/ascii.png");
    //?} else {
    /*private static final ResourceLocation LETTERS =
        ResourceLocation.fromNamespaceAndPath(Luminel.MOD_ID, "loading_letters");
    private static final ResourceLocation PICTURE = ResourceLocation.withDefaultNamespace("textures/font/ascii.png");
    *///?}
    /** The picture's letters: so many texels to a side, and so many in a row. */
    private static final int CELL = 8;
    private static final int CELLS = 16;
    private static final int SPACE = 4;
    /** The game's bar as it draws it: where its middle lies down the screen, and half its height. */
    private static final double BAR = 0.8325;
    private static final int BAR_HALF = 5;
    private static final int LINE = CELL + 3;
    private static final int OUR_BAR = 3;
    private static final int WHITE = 255;
    private static final int NOTE = 200;
    private static final int FAINT = 130;
    private static final int EMPTY = 70;

    /** How wide each letter is; null until the picture is read. */
    private static int[] widths;
    /** Whether drawing has failed, which is then left be. */
    private static boolean failed;

    //? if >=26.1 {
    /*private final GuiGraphicsExtractor graphics;

    private LoadingLine(GuiGraphicsExtractor graphics) {
        this.graphics = graphics;
    }

    /^* Draws it over the game's loading screen, on which nothing it does may fail. ^/
    public static void draw(GuiGraphicsExtractor graphics) {
    *///?} else {
    private final GuiGraphics graphics;

    private LoadingLine(GuiGraphics graphics) {
        this.graphics = graphics;
    }

    /** Draws it over the game's loading screen, on which nothing it does may fail. */
    public static void draw(GuiGraphics graphics) {
    //?}
        if (failed || !Preparing.shown()) {
            return;
        }
        try {
            widths = widths == null ? readLetters() : widths;
            new LoadingLine(graphics).draw();
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            Luminel.LOGGER.warn("The loading screen can't tell how far Luminel's shaders are", e);
        }
    }

    private void draw() {
        int bar = (int) (graphics.guiHeight() * BAR);
        int half = (int) (Math.min(graphics.guiWidth() * 0.75, graphics.guiHeight()) * 0.5);
        int left = graphics.guiWidth() / 2 - half;
        int above = bar - BAR_HALF - 2 * LINE - 2;
        line(Preparing.NAME + Preparing.stage(Preparing::text), above, WHITE);
        graphics.fill(left, above + LINE, left + 2 * half, above + LINE + OUR_BAR, white(EMPTY));
        graphics.fill(left, above + LINE, left + (int) (2 * half * Preparing.share()), above + LINE + OUR_BAR,
            white(WHITE));
        int under = bar + BAR_HALF + 4;
        String note = Preparing.text("start");
        for (String part : Preparing.lines(note, widthOf(note) < graphics.guiWidth() - 2 * CELL)) {
            line(part, under, NOTE);
            under += LINE;
        }
        if (under + CELL < graphics.guiHeight()) {
            line(Preparing.line(Preparing::text), under, FAINT);
        }
    }

    private void line(String text, int y, int alpha) {
        int x = (graphics.guiWidth() - widthOf(text)) / 2;
        for (char letter : text.toCharArray()) {
            letter(letter, x, y, alpha);
            x += advance(letter);
        }
    }

    private void letter(char letter, int x, int y, int alpha) {
        int u = letter % CELLS * CELL;
        int v = letter / CELLS * CELL;
        //? if >=26.4 {
        /*graphics.blit(GuiPipeline.TEXTURED, LETTERS, x, y, u, v, CELL, CELL, CELLS * CELL, CELLS * CELL,
            white(alpha));
        *///?} else if >=1.21.11 {
        graphics.blit(RenderPipelines.GUI_TEXTURED, LETTERS, x, y, u, v, CELL, CELL, CELLS * CELL, CELLS * CELL,
            white(alpha));
        //?} else {
        /*// The bar's fill leaves blending off.
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.setColor(1F, 1F, 1F, (float) alpha / WHITE);
        graphics.blit(LETTERS, x, y, u, v, CELL, CELL, CELLS * CELL, CELLS * CELL);
        graphics.setColor(1F, 1F, 1F, 1F);
        RenderSystem.disableBlend();
        *///?}
    }

    private static int white(int alpha) {
        return alpha << 24 | 0xFFFFFF;
    }

    private static int widthOf(String text) {
        return text.chars().map(LoadingLine::advance).sum();
    }

    private static int advance(int letter) {
        return letter == ' ' ? SPACE : widths[letter] + 1;
    }

    /** Hands the game the picture of its letters and gives how wide each is. */
    private static int[] readLetters() {
        Minecraft game = Minecraft.getInstance();
        //? if >=26.3 {
        /*ResourceProvider pack = game.getVanillaPackResources().asResourceManager();
        *///?} else
        ResourceProvider pack = game.getVanillaPackResources().asProvider();
        try (InputStream picture = pack.open(PICTURE)) {
            NativeImage letters = NativeImage.read(picture);
            int[] found = new int[CELLS * CELLS];
            for (int letter = 0; letter < found.length; letter++) {
                found[letter] = widthIn(letters, letter % CELLS * CELL, letter / CELLS * CELL);
            }
            //? if >=26.4 {
            /*game.getTextureManager().registerProvider(LETTERS,
                new ExternalTextureProvider(TextureResources.from2dImage(LETTERS::toString, letters)));
            letters.close();
            *///?} else if >=1.21.11 {
            game.getTextureManager().register(LETTERS, new DynamicTexture(LETTERS::toString, letters));
            //?} else
            /*game.getTextureManager().register(LETTERS, new DynamicTexture(letters));*/
            return found;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static int widthIn(NativeImage letters, int left, int top) {
        int most = 0;
        for (int at = 0; at < CELL * CELL; at++) {
            int x = left + at % CELL;
            int y = top + at / CELL;
            //? if >=1.21.11 {
            int texel = letters.getPixel(x, y);
            //?} else
            /*int texel = letters.getPixelRGBA(x, y);*/
            most = texel >>> 24 == 0 ? most : Math.max(most, at % CELL + 1);
        }
        return most;
    }
}
