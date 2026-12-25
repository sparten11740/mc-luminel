package dev.luminel.render;

import dev.luminel.backend.Frame;

/** What a version's GPU API does for the beams of lights in the air ({@link Haze}). */
public interface HazeGpu {
    /** Whether the plain beams' shaders are there, or the {@code rich} ones' too; has those compiled that are not. */
    boolean ready(boolean rich);

    /** Whether the driver has refused a shader of the plain beams since the game last loaded its resources. */
    boolean refused();

    /**
     * Draws the beams the block last written lays out ({@link HazeBlock}) by three passes: the nearest and the farthest
     * depth, as the level left it, of each {@code spacing} pixels across and up; the beams as far as both, adding up in
     * a target as coarse, from the lights' blocks as last written and the pass's volumes; and that eased and screened
     * into the frame's target, each pixel by its own depth and the one behind its water or glass. Throws where the
     * device refuses a target.
     */
    void draw(Frame frame, DepthGpu.Pass pass, HazeBlock.Beams beams, int spacing);

    /**
     * Empties the picture's alpha, in which the game's improved transparency then leaves how opaque what is clear at
     * each pixel is, for {@link #draw} to dim the beams behind by; false where the game does not, or while the shaders
     * for it are not there.
     */
    default boolean emptyAlpha(Frame frame) {
        return false;
    }

    /** Fills the picture's alpha again if {@link #emptyAlpha} has emptied it. */
    default void fillAlpha() {
    }

    /** What times the three passes together. */
    PassClock clock();

    /** Frees the targets, made again when next drawn. */
    void release();
}
