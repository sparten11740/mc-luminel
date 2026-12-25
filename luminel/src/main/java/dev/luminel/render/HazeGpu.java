package dev.luminel.render;

import dev.luminel.backend.Frame;

/** What a version's GPU API does for the beams of lights in the air ({@link Haze}). */
public interface HazeGpu {
    /** Whether the beams' shaders are there; has those compiled that are not. */
    boolean ready();

    /** Whether the driver has refused one of them since the game last loaded its resources. */
    boolean refused();

    /**
     * Draws the beams the block last written lays out ({@link HazeBlock}) by three passes: the nearest and the farthest
     * depth, as the level left it, of each {@code spacing} pixels across and up; the beams as far as both, adding up in
     * a target as coarse, from the lights' blocks as last written and the pass's volumes; and that eased and screened
     * into the frame's target, each pixel by its own depth and the one behind its water or glass. Throws where the
     * device refuses a target.
     */
    void draw(Frame frame, DepthGpu.Pass pass, int beams, int spacing);

    /** What times the three passes together. */
    PassClock clock();

    /** Frees the targets, made again when next drawn. */
    void release();
}
