package dev.luminel.render;

import java.util.Locale;

/** What a player sees by one of Luminel's shaders, as the loading screen names it, in the order they compile. */
public enum ShaderStage {
    /** The first pass where the game light round the camera holds sky light. */
    SKY,
    /** It where that holds none. */
    CAVES,
    /** It with a light in place of its block's own, as a torch's or a lamp's. */
    BLOCKS,
    /** It while one of those fades. */
    FADES,
    /** The second pass. */
    WATER,
    /** Those of particles and of the hand; and of mods' quads, too few to name. */
    PARTICLES,
    /** Those lighting the items in their own target, which only Fabulous graphics have before 26.1. */
    ITEMS,
    /** Those drawing lights through their masks. */
    MASKS;

    /** Its name in the language file. */
    String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The stage of a shader or a pipeline by its name, which every version builds alike. */
    static ShaderStage of(String name) {
        if (name.contains("masked")) {
            return MASKS;
        }
        if (name.contains("_items")) {
            return ITEMS;
        }
        if (!name.contains("depth_lights")) {
            return PARTICLES;
        }
        if (name.contains("translucent")) {
            return WATER;
        }
        if (name.contains("fading")) {
            return FADES;
        }
        return name.contains("stand_in") ? BLOCKS : name.contains("sky") || name.contains("composite") ? SKY : CAVES;
    }
}
