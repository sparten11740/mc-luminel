package dev.luminel.render;

import java.util.function.Supplier;

/**
 * A target of Luminel's the game draws into by its own code, as the lightmap without its flicker each version tree's
 * {@code SteadyLightmap} has it draw: made as first asked for, given out to one draw at a time, as that draw runs the
 * very code that asks, and served once drawn into, the game's own serving before.
 */
public final class DrawnByGame<T> {
    private final Supplier<T> make;
    private T target;
    private boolean drawing;
    private boolean drawn;

    public DrawnByGame(Supplier<T> make) {
        this.make = make;
    }

    /** The target to draw into now, made as first asked for; null while it is being drawn into. */
    public T drawInto() {
        if (drawing) {
            return null;
        }
        if (target == null) {
            target = make.get();
        }
        drawing = true;
        return target;
    }

    /** Notes that the draw given the target is over, and whether it ran its course. */
    public void drawnInto(boolean ran) {
        drawing = false;
        drawn |= ran;
    }

    /** The target once drawn into, else the game's own. */
    public T orGame(T game) {
        return drawn ? target : game;
    }
}
