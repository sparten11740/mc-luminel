package dev.luminel.render;

/**
 * How often the game has loaded its resources again: those keeping what they read from them compare it with the count
 * they read it at. Asked on the render thread.
 */
final class Reloads {
    /** The game's models as last asked, which every load makes anew ({@link BlockSurfaces#models}). */
    private Object models;
    private int count;

    int count() {
        Object now = BlockSurfaces.models();
        if (models != null && now != models) {
            count++;
        }
        models = now;
        return count;
    }
}
