package dev.luminel.backend;

/**
 * What a backend does beyond drawing the lights it is handed, which the pick, the status and the frame go by.
 *
 * @param shadows          whether it keeps light off surfaces that solid blocks hide from it, for the lights that ask;
 *                         false for a backend whose light passes walls to its reach
 * @param shipShadows      whether the blocks of Sable's ships hide light too
 * @param standIns         whether a light told to stand in for its block's game light does
 *                         ({@link dev.luminel.api.Light#standingIn})
 * @param ontoPicture      whether it lays the light on the game's picture itself, where it is handed the frame, after
 *                         which mods are told the frame's light is drawn ({@code LuminelApi.afterLights}); false where
 *                         another mod or a shader pack draws the light at a moment of its own
 * @param insideShaderPack whether it hands a shader pack the lights for the pack to light its world with
 *                         (docs/shader-packs.md): such a backend stays up while a pack draws the world, whatever the
 *                         player's setting for drawing over packs, and is handed each frame's lights before the level
 *                         is drawn
 */
public record Capabilities(boolean shadows, boolean shipShadows, boolean standIns, boolean ontoPicture,
    boolean insideShaderPack) {
    /** A backend that only draws the lights it is handed. */
    public static final Capabilities PLAIN = new Capabilities(false, false, false, false, false);

    /** The same, with shadows. */
    public Capabilities andShadows() {
        return new Capabilities(true, shipShadows, standIns, ontoPicture, insideShaderPack);
    }

    /** The same, with ships' shadows if {@code drawn}. */
    public Capabilities andShipShadows(boolean drawn) {
        return new Capabilities(shadows, drawn, standIns, ontoPicture, insideShaderPack);
    }

    /** The same, with lights standing in. */
    public Capabilities andStandIns() {
        return new Capabilities(shadows, shipShadows, true, ontoPicture, insideShaderPack);
    }

    /** The same, laying the light on the game's picture itself. */
    public Capabilities andOntoPicture() {
        return new Capabilities(shadows, shipShadows, standIns, true, insideShaderPack);
    }

    /** The same, handing a shader pack the lights. */
    public Capabilities andInsideShaderPack() {
        return new Capabilities(shadows, shipShadows, standIns, ontoPicture, true);
    }
}
