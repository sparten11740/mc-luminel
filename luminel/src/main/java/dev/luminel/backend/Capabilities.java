package dev.luminel.backend;

/**
 * What a backend does beyond drawing the lights it is handed, which the pick, the status and the frame go by.
 *
 * @param shadows          whether solid blocks stop light, for the lights that ask
 * @param shipShadows      whether the blocks of Sable's ships stop light too
 * @param standIns         whether a light told to stand in for its block's game light does
 *                         ({@link dev.luminel.api.Light#standsIn(boolean)})
 * @param ontoPicture      whether it lays the light on the game's picture itself, after which mods are told
 *                         ({@code LuminelApi.drawAfterLights}); false where another mod or a shader pack draws it
 * @param insideShaderPack whether it hands a shader pack the lights to light its world with (docs/shader-packs.md):
 *                         it stays up under a pack whatever the player's setting, and is handed the lights before the
 *                         level is drawn
 * @param keepsFullBright  whether it leaves pixels marked full-bright as drawn once a mod marks, outside a shader pack
 * @param spotMasks        whether it shines spot lights through their masks
 */
public record Capabilities(boolean shadows, boolean shipShadows, boolean standIns, boolean ontoPicture,
    boolean insideShaderPack, boolean keepsFullBright, boolean spotMasks) {
    /** A backend that only draws the lights it is handed. */
    public static final Capabilities PLAIN = new Capabilities(false, false, false, false, false, false,
        false);

    /** The same, with shadows. */
    public Capabilities andShadows() {
        return new Capabilities(true, shipShadows, standIns, ontoPicture, insideShaderPack, keepsFullBright,
            spotMasks);
    }

    /** The same, with ships' shadows if {@code drawn}. */
    public Capabilities andShipShadows(boolean drawn) {
        return new Capabilities(shadows, drawn, standIns, ontoPicture, insideShaderPack, keepsFullBright,
            spotMasks);
    }

    /** The same, with lights standing in. */
    public Capabilities andStandIns() {
        return new Capabilities(shadows, shipShadows, true, ontoPicture, insideShaderPack, keepsFullBright,
            spotMasks);
    }

    /** The same, laying the light on the game's picture itself. */
    public Capabilities andOntoPicture() {
        return new Capabilities(shadows, shipShadows, standIns, true, insideShaderPack, keepsFullBright,
            spotMasks);
    }

    /** The same, handing a shader pack the lights. */
    public Capabilities andInsideShaderPack() {
        return new Capabilities(shadows, shipShadows, standIns, ontoPicture, true, keepsFullBright,
            spotMasks);
    }

    /** The same, keeping pixels marked full-bright as drawn if {@code kept}. */
    public Capabilities andKeepsFullBright(boolean kept) {
        return new Capabilities(shadows, shipShadows, standIns, ontoPicture, insideShaderPack, kept,
            spotMasks);
    }

    /** The same, shining spot lights through their masks. */
    public Capabilities andSpotMasks() {
        return new Capabilities(shadows, shipShadows, standIns, ontoPicture, insideShaderPack, keepsFullBright, true);
    }
}
