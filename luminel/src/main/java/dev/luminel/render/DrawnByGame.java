package dev.luminel.render;

import dev.luminel.Luminel;
import java.util.function.Supplier;

/**
 * A target of Luminel's the game draws into by its own code, as the lightmap without its flicker each version tree's
 * {@code SteadyLightmap} has it draw: made as first asked for, given out to one draw at a time, as that draw runs the
 * very code that asks, and served once drawn into, the game's own serving before. Which of the two is served is logged
 * as first served and again should it change, as the draw rests on mixins that need not apply.
 */
public final class DrawnByGame<T> {
    /** What the target is, as the log names it. */
    private final String name;
    private final Supplier<T> make;
    private T target;
    private boolean drawing;
    private boolean drawn;
    /** Whether the target was served when last logged; null before it was first asked for. */
    private Boolean logged;

    public DrawnByGame(String name, Supplier<T> make) {
        this.name = name;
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
        if (logged == null || logged != drawn) {
            logged = drawn;
            if (drawn) {
                Luminel.LOGGER.info("The light pass reads Luminel's {}", name);
            } else {
                Luminel.LOGGER.info("The light pass reads the game's own in place of Luminel's {}, not drawn", name);
            }
        }
        return drawn ? target : game;
    }
}
