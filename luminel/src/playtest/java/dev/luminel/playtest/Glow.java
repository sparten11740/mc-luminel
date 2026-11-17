package dev.luminel.playtest;

import dev.luminel.api.LightHandle;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;

/**
 * A mod's own glow as the play tests draw one: red translucent squares on the pad, as strong as the script's light
 * they stand for is not shown, as a mod cross-fades its fallback with Luminel's light. Drawn over the light as the
 * frame's quads, from {@code LuminelApi.drawAfterLights}, as a mod should.
 */
final class Glow {
    /** A square's side, in blocks. */
    private static final double SIDE = 2;
    /** The glow's colour, rrggbb, and how much of it shows while its light is not shown at all, from 0 to 1. */
    private static final int RGB = 0xFF2010;
    private static final float STRENGTH = 0.35F;

    private final ScriptLights lights;
    private boolean on;
    private double x;
    private double y;
    private double z;
    /** The name of the script's light the glow gives way to, or null for a glow at full strength. */
    private String light;
    private int squares;
    private boolean additive;

    Glow(ScriptLights lights) {
        this.lights = lights;
    }

    /**
     * Draws the glow from the next frame, giving way to that light: so many squares side by side, laid out in a square
     * centred there, blended over the picture or added to it.
     */
    void show(double x, double y, double z, String light, int squares, boolean additive) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.light = light;
        this.squares = squares;
        this.additive = additive;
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
        LitQuads quads = additive ? frame.additiveQuads() : frame.quads();
        int argb = argb();
        int across = (int) Math.ceil(Math.sqrt(squares));
        double west = x - across * SIDE / 2;
        double north = z - across * SIDE / 2;
        for (int square = 0; square < squares; square++) {
            square(quads, west + square % across * SIDE, north + square / across * SIDE, argb);
        }
    }

    /** The glow's colour, argb, as strong as its light is not shown this frame. */
    private int argb() {
        LightHandle handle = light == null ? null : lights.handle(light);
        float shown = handle == null ? 0F : handle.shown();
        return Math.round(255 * STRENGTH * (1F - shown)) << 24 | RGB;
    }

    /** A flat square facing up, from its north-west corner. */
    private void square(LitQuads quads, double west, double north, int argb) {
        quads.corner(west, y, north, argb);
        quads.corner(west, y, north + SIDE, argb);
        quads.corner(west + SIDE, y, north + SIDE, argb);
        quads.corner(west + SIDE, y, north, argb);
    }
}
