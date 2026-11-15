package dev.luminel.render;

/**
 * How our depth renderer shapes the light it adds to a surface, since lighting from the depth buffer alone never
 * knows the surface's own colour. The three are kept side by side to be compared in game, and the command switches
 * between them; the shader is compiled once for each as its {@code SHAPING} define.
 */
public enum Shaping {
    /** The light's colour added as it is: a red light leaves red on any surface, grey stone included. */
    ADDITIVE,
    /** The light multiplied by the colour already on screen, so it brightens what the surface shows and leaves black
     * black; the lit scene's own darkness damps it. */
    SCENE,
    /** The light in the hue of the colour on screen with that colour's brightness taken out, so a dark red carpet
     * lights red as strongly as a white floor lights white, and a near-black surface takes the light's own colour. */
    HUE;

    /** The define's value in the shader, where the mode is chosen with {@code #if}. */
    public int define() {
        return ordinal();
    }

    /**
     * Whether a renderer lighting the whole screen in one pass reads the scene's colour, which costs a copy of the
     * colour target each frame: HUE does, and SCENE takes it from the blend, which multiplies by what is on screen.
     */
    public boolean readsScene() {
        return this == HUE;
    }

    /**
     * Whether the light is shaped by the colour on screen, which a renderer blending each light on its own reads from
     * a copy of the colour target: blended light by light, SCENE would multiply by the lights before too.
     */
    public boolean shapedByScene() {
        return this != ADDITIVE;
    }

    /**
     * Whether the surface term (the player's {@code surfaceColour} setting) shapes this mode's light: only one the
     * colour on screen does not shape already, the light's own colour.
     */
    public boolean takesSurfaceColour() {
        return !shapedByScene();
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
