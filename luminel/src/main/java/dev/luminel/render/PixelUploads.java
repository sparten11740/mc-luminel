package dev.luminel.render;

import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;

/**
 * Writes rectangles of RGBA8 texels into an OpenGL texture through a pixel unpack buffer, which the driver copies on
 * the GPU in order with the passes reading the texture. Written from memory, a texture an earlier frame's pass may
 * still read makes a driver such as macOS's wait for that pass first.
 */
final class PixelUploads {
    private static final int TEXEL_BYTES = 4;
    /** The buffer every write goes through, made at the first; OpenGL's one context holds it for the session. */
    private static int buffer;

    private PixelUploads() {
    }

    /**
     * Writes into a mip level of the texture bound to {@code GL_TEXTURE_2D}, its rows packed, as the caller's unpack
     * state says.
     */
    static void write(int level, int x, int y, int width, int height, ByteBuffer texels) {
        if (texels.remaining() < width * height * TEXEL_BYTES) {
            // GL would refuse it without a word and keep the old texels.
            throw new IllegalArgumentException(texels.remaining() + " bytes for " + width + "x" + height + " texels");
        }
        if (buffer == 0) {
            buffer = GL15C.glGenBuffers();
        }
        GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, buffer);
        // A fresh store each write, so none waits for the GPU to copy the last; the driver frees that one once it has.
        GL15C.glBufferData(GL21C.GL_PIXEL_UNPACK_BUFFER, texels, GL15C.GL_STREAM_DRAW);
        GL11C.glTexSubImage2D(GL11C.GL_TEXTURE_2D, level, x, y, width, height, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE,
            0L);
        GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, 0);
    }
}
