package dev.luminel.render;

import dev.luminel.Luminel;
import org.lwjgl.opengl.ARBTextureBarrier;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.NVTextureBarrier;

/**
 * The OpenGL driver's texture barrier, after which a pass may read the colour it draws into at its own pixel, as the
 * light pass reads the scene, so none is copied: OpenGL 4.5's, or the ARB's or NVIDIA's extension.
 */
final class TextureBarrier {
    private TextureBarrier() {
    }

    /**
     * The barrier of the context current on this thread, or null where its driver has none; the log says once which,
     * so a player's log tells whether the main colour is read in place or copied.
     */
    static Runnable find() {
        GLCapabilities driver = GL.getCapabilities();
        Runnable barrier = null;
        String which = null;
        if (driver.OpenGL45) {
            barrier = GL45C::glTextureBarrier;
            which = "OpenGL 4.5's";
        } else if (driver.GL_ARB_texture_barrier) {
            barrier = ARBTextureBarrier::glTextureBarrier;
            which = "the ARB's";
        } else if (driver.GL_NV_texture_barrier) {
            barrier = NVTextureBarrier::glTextureBarrierNV;
            which = "NVIDIA's";
        }
        if (barrier == null) {
            Luminel.LOGGER.info("The light pass's main colour is copied: the driver has no texture barrier");
        } else {
            Luminel.LOGGER.info("The light pass's main colour is read in place behind {} texture barrier", which);
        }
        return barrier;
    }

    /** None on a device of another backend than OpenGL, which the log says once. */
    static Runnable none(String backend) {
        Luminel.LOGGER.info("The light pass's main colour is copied: the device is {}'s", backend);
        return null;
    }
}
