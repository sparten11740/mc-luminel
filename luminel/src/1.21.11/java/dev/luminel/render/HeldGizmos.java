package dev.luminel.render;

/**
 * What a collection of the game's gizmos holds and last gave out, which each loader's mixin on it gives it: for whether
 * a frame draws any, debug lines the second pass would light ({@link TranslucentDraws}).
 */
public interface HeldGizmos {
    /** Whether it holds any gizmo, kept or for this frame alone. */
    boolean luminel$holdsAny();

    /** Whether it gave any out as it was last drained into a frame's. */
    boolean luminel$drainedAny();
}
