package dev.luminel.backend;

/**
 * What a backend does beyond drawing the lights it is handed, which the pick, the status and the frame go by.
 *
 * @param shadows          whether solid blocks stop light, for the lights that ask
 * @param shipShadows      whether the blocks of Sable's ships stop light too
 * @param standIns         whether a light told to stand in for its block's game light does
 *                         ({@link dev.luminel.api.Light#standingIn})
 * @param ontoPicture      whether it lays the light on the game's picture itself, after which mods are told
 *                         ({@code LuminelApi.drawAfterLights}); false where another mod or a shader pack draws it
 * @param insideShaderPack whether it hands a shader pack the lights to light its world with (docs/shader-packs.md):
 *                         it stays up under a pack whatever the player's setting, and is handed the lights before the
 *                         level is drawn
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
