package dev.luminel.playtest;

import dev.luminel.api.LightHandle;
import dev.luminel.api.LitDrawing;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;
import dev.luminel.api.LuminelApi;

/**
 * A mod's own glow as the play tests draw one: translucent squares on the pad, red unless told, as strong as the
 * script's light they stand for is not shown, as a mod cross-fades its fallback with Luminel's light. Drawn over the
 * light as the frame's quads, from {@code LuminelApi.drawAfterLights}, as a mod should; or as its overlay quads, as a
 * mod draws a preview or a marker, lying flat or standing upright; each square showing a texture whole, tinted by its
 * color, if told one.
 */
final class Glow {
    /** A square's side, in blocks. */
    private static final double SIDE = 2;
    /** The glow's color unless told, rrggbb, and how much shows while its light is not shown at all, from 0 to 1. */
    static final int RED = 0xFF2010;
    static final float STRENGTH = 0.35F;
    /** How far over each square the square above it lies, in blocks: nearer a camera looking down. */
    private static final double ABOVE = 1;

    private final ScriptLights lights;
    /** Register only while visible. An idle callback would keep frames running in tests of pack lights alone. */
    private LitDrawing drawing;
    private double x;
    private double y;
    private double z;
    /** The name of the script's light the glow gives way to, or null for a glow at full strength. */
    private String light;
    private int squares;
    private Blend blend;
    private float strength;
    /** Whether the squares stand upright, facing west and east, centered on the glow's place, not lying flat. */
    private boolean upright;
    private int rgb;
    /** The color, rrggbb, of a square above each, added before it as a mod adds its nearest first; or null. */
    private Integer above;
    /** The id of the texture the squares show, the squares above excepted, or null for none. */
    private String texture;

    /** Which of a frame's quads the glow is drawn as. */
    enum Blend {
        ALPHA, ADD, OVERLAY;

        LitQuads of(LitFrame frame) {
            return switch (this) {
                case ALPHA -> frame.beforeTranslucents();
                case ADD -> frame.additiveBeforeTranslucents();
                case OVERLAY -> frame.afterTranslucents();
            };
        }
    }

    /**
     * How the glow is drawn: as which quads, how strongly while its light is not shown, upright or flat, and the id of
     * the texture it shows or null.
     */
    record Look(Blend blend, float strength, boolean upright, String texture) {
    }

    /** Where a square adds its corners: at u, v across the glow's texture, if it has one. */
    private interface Corners {
        void add(double x, double y, double z, float u, float v, int argb);
    }

    Glow(ScriptLights lights) {
        this.lights = lights;
    }

    /**
     * Draws the glow from the next frame, giving way to that light: so many squares side by side, laid out in a square
     * centered there, drawn as its look says, in a color, with a square of another above each or not.
     */
    void show(double x, double y, double z, String light, int squares, Look look, int rgb, Integer above) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.light = light;
        this.squares = squares;
        blend = look.blend();
        strength = look.strength();
        upright = look.upright();
        texture = look.texture();
        this.rgb = rgb;
        this.above = above;
        if (drawing == null) {
            drawing = LuminelApi.drawAfterLights(this::afterLights);
        }
    }

    void hide() {
        if (drawing != null) {
            drawing.remove();
            drawing = null;
        }
    }

    boolean announced() {
        return drawing != null && drawing.calledThisFrame();
    }

    /** The moment after the lights: adds the glow's quads to the frame. */
    private void afterLights(LitFrame frame) {
        if (drawing == null) {
            return;
        }
        LitQuads quads = blend.of(frame);
        Corners plain = (cornerX, cornerY, cornerZ, u, v, argb) -> quads.corner(cornerX, cornerY, cornerZ, argb);
        Corners corners = texture == null ? plain : quads.textured(texture)::corner;
        int alpha = alpha() << 24;
        if (upright) {
            standing(corners, alpha | rgb);
            return;
        }
        int across = (int) Math.ceil(Math.sqrt(squares));
        double west = x - across * SIDE / 2;
        double north = z - across * SIDE / 2;
        for (int square = 0; square < squares; square++) {
            double squareWest = west + square % across * SIDE;
            double squareNorth = north + square / across * SIDE;
            if (above != null) {
                square(plain, squareWest, y + ABOVE, squareNorth, alpha | above);
            }
            square(corners, squareWest, y, squareNorth, alpha | rgb);
        }
    }

    /** The glow's alpha, as strong as its light is not shown this frame. */
    private int alpha() {
        LightHandle handle = light == null ? null : lights.handle(light);
        float visible = handle == null ? 0F : handle.visibility();
        return Math.round(255 * strength * (1F - visible));
    }

    /** One square standing upright, facing west and east, its middle at the glow's place, a texture's top on top. */
    private void standing(Corners corners, int argb) {
        double half = SIDE / 2;
        corners.add(x, y - half, z - half, 0F, 1F, argb);
        corners.add(x, y - half, z + half, 1F, 1F, argb);
        corners.add(x, y + half, z + half, 1F, 0F, argb);
        corners.add(x, y + half, z - half, 0F, 0F, argb);
    }

    /** A flat square facing up, from its north-west corner. */
    private static void square(Corners corners, double west, double up, double north, int argb) {
        corners.add(west, up, north, 0F, 0F, argb);
        corners.add(west, up, north + SIDE, 0F, 1F, argb);
        corners.add(west + SIDE, up, north + SIDE, 1F, 1F, argb);
        corners.add(west + SIDE, up, north, 1F, 0F, argb);
    }
}
