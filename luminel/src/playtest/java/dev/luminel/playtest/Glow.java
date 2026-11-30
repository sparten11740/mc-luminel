package dev.luminel.playtest;

import dev.luminel.api.LightHandle;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;

/**
 * A mod's own glow as the play tests draw one: translucent squares on the pad, red unless told, as strong as the
 * script's light they stand for is not shown, as a mod cross-fades its fallback with Luminel's light. Drawn over the
 * light as the frame's quads, from {@code LuminelApi.drawAfterLights}, as a mod should; or as its overlay quads, as a
 * mod draws a preview or a marker, lying flat or standing upright.
 */
final class Glow {
    /** A square's side, in blocks. */
    private static final double SIDE = 2;
    /** The glow's colour unless told, rrggbb, and how much shows while its light is not shown at all, from 0 to 1. */
    static final int RED = 0xFF2010;
    static final float STRENGTH = 0.35F;
    /** How far over each square the square above it lies, in blocks: nearer a camera looking down. */
    private static final double ABOVE = 1;

    private final ScriptLights lights;
    private boolean on;
    private double x;
    private double y;
    private double z;
    /** The name of the script's light the glow gives way to, or null for a glow at full strength. */
    private String light;
    private int squares;
    private Blend blend;
    private float strength;
    /** Whether the squares stand upright, facing west and east, centred on the glow's place, not lying flat. */
    private boolean upright;
    private int rgb;
    /** The colour, rrggbb, of a square above each, added before it as a mod adds its nearest first; or null. */
    private Integer above;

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

    /** How the glow is drawn: as which quads, how strongly while its light is not shown, and upright or flat. */
    record Look(Blend blend, float strength, boolean upright) {
    }

    Glow(ScriptLights lights) {
        this.lights = lights;
    }

    /**
     * Draws the glow from the next frame, giving way to that light: so many squares side by side, laid out in a square
     * centred there, drawn as its look says, in a colour, with a square of another above each or not.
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
        this.rgb = rgb;
        this.above = above;
        on = true;
    }

    void hide() {
        on = false;
    }

    /** The moment after the lights: adds the glow's quads to the frame. */
    void afterLights(LitFrame frame) {
        if (!on) {
            return;
        }
        LitQuads quads = blend.of(frame);
        int alpha = alpha() << 24;
        if (upright) {
            standing(quads, alpha | rgb);
            return;
        }
        int across = (int) Math.ceil(Math.sqrt(squares));
        double west = x - across * SIDE / 2;
        double north = z - across * SIDE / 2;
        for (int square = 0; square < squares; square++) {
            double squareWest = west + square % across * SIDE;
            double squareNorth = north + square / across * SIDE;
            if (above != null) {
                square(quads, squareWest, y + ABOVE, squareNorth, alpha | above);
            }
            square(quads, squareWest, y, squareNorth, alpha | rgb);
        }
    }

    /** The glow's alpha, as strong as its light is not shown this frame. */
    private int alpha() {
        LightHandle handle = light == null ? null : lights.handle(light);
        float shown = handle == null ? 0F : handle.shown();
        return Math.round(255 * strength * (1F - shown));
    }

    /** One square standing upright, facing west and east, its middle at the glow's place. */
    private void standing(LitQuads quads, int argb) {
        double half = SIDE / 2;
        quads.corner(x, y - half, z - half, argb);
        quads.corner(x, y - half, z + half, argb);
        quads.corner(x, y + half, z + half, argb);
        quads.corner(x, y + half, z - half, argb);
    }

    /** A flat square facing up, from its north-west corner. */
    private static void square(LitQuads quads, double west, double up, double north, int argb) {
        quads.corner(west, up, north, argb);
        quads.corner(west, up, north + SIDE, argb);
        quads.corner(west + SIDE, up, north + SIDE, argb);
        quads.corner(west + SIDE, up, north, argb);
    }
}
