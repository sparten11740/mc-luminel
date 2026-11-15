package dev.luminel.render;

/**
 * How our depth renderer shapes the light it adds to a surface, since lighting from the depth buffer alone never
 * knows the surface's own colour. The three are kept side by side to be compared in game, and the command switches
 * between them; the shader is compiled once for each as its {@code SHAPING} define.
 */
public enum Shaping {
    /** The light's own colour screened into the headroom the surface has left, grown first by what the surface
     * showed, multiplied by the surface's own colour where the game's light shows it: a red light leaves red on white
     * concrete, less of it on lime wool and grey stone and next to none on black wool, and all of it on any surface in
     * a room too dark for its colour to show. */
    ADDITIVE(true),
    /** The light multiplied by the colour already on screen, so it brightens what the surface shows and leaves black
     * black; the lit scene's own darkness damps it. */
    SCENE(false),
    /** The light in the hue of the colour on screen with that colour's brightness taken out, so a dark red carpet
     * lights red as strongly as a white floor lights white, and a near-black surface takes the light's own colour. */
    HUE(false);

    private final boolean readsGameLight;

    Shaping(boolean readsGameLight) {
        this.readsGameLight = readsGameLight;
    }

    /**
     * Whether the shader reads the game's own light, its lightmap and the grid of it round the camera
     * ({@link GameLightGrid}), to take it out of what a surface shows and find the surface's own colour; the scene and
     * hue shapings shape light by the scene as it is.
     */
    public boolean readsGameLight() {
        return readsGameLight;
    }

    /** The define's value in the shader, where the mode is chosen with {@code #if}. */
    public int define() {
        return ordinal();
    }

    /** The mode of that name, as the command spells it, or null. */
    public static Shaping byName(String name) {
        for (Shaping shaping : values()) {
            if (shaping.name().equalsIgnoreCase(name)) {
                return shaping;
            }
        }
        return null;
    }
}
