package dev.luminel.render;

import dev.luminel.backend.Frame;
import java.nio.ByteBuffer;

/**
 * What a version's GPU API does for our renderer ({@link DepthLights}), which keeps the lights' state and runs each
 * frame's sequence on it: textures made and written, uniform blocks written, the scene copied, the one pass drawn and
 * timed. Everything else is the same on every version.
 */
public interface DepthGpu {
    /** An RGBA8 texture of the renderer's, clamped to its edges. */
    interface Texture {
        /** Writes a rectangle of texels, its rows one after another. */
        void write(int x, int y, int width, int height, ByteBuffer texels);

        /** Frees the texture. */
        void close();
    }

    /** The textures a pass reads besides the scene, the depth and the game's lightmap. */
    record Pass(Texture volumes, Texture tiles, Texture gameLight, Texture gameLightWithout) {
        /** Whether the frame has a light standing in, drawn unblended by the stand-in shader. */
        public boolean standIn() {
            return gameLightWithout != null;
        }
    }

    /** Whether this version's shader reads the ships' shadows' block ({@link ShaderContract.Block#SHIP_SHADOWS}). */
    boolean shipShadows();

    /** The depth where nothing was drawn: 1, or 0 where the game draws depth reversed. */
    float farDepth();

    /** Whether the depth buffer holds clip-space depth as it is, from 0 to 1, rather than moved there from -1..1. */
    boolean depthZeroToOne();

    /**
     * Whether a frame's lights can be drawn into its target now: its colour and depth are there and the shaders are
     * loaded. Asked before anything of the frame is written.
     */
    boolean ready(Frame frame);

    /** Makes a texture, read with linear filtering between its texels or texel by texel. */
    Texture texture(String label, int width, int height, boolean linear);

    /** Writes a uniform block for this frame's pass, as far as {@code written} holds it. */
    void write(ShaderContract.Block block, ByteBuffer written);

    /** Copies the target's colour for the pass to read, since a pass cannot read what it writes. */
    void copyScene(Frame frame);

    /** Draws the lights' quad into the target's colour, from the blocks written and the textures given. */
    void draw(Frame frame, Pass pass);

    /**
     * Draws mods' quads over the lit picture, {@code quads} of them, each four corners of 16 bytes as
     * {@code LitQuads.corners} gives them: blended ONE, ONE_MINUS_SRC_ALPHA, tested against the scene's depth without
     * writing it, seen from both sides, and faded by the game's fog if {@code fogged}.
     */
    void drawQuads(Frame frame, ByteBuffer corners, int quads, boolean fogged);

    /** What times the pass, begun before the scene's copy and ended after the quad. */
    PassClock clock();

    /** Frees the scene's copy and whatever else it keeps on the GPU between frames, to be made again when drawn. */
    void release();
}
