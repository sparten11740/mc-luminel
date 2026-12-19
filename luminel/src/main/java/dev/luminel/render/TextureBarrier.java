package dev.luminel.render;

import dev.luminel.Luminel;
import org.lwjgl.opengl.ARBTextureBarrier;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.NVTextureBarrier;

/**
 * Returns an OpenGL barrier for reading the scene in place, or null to copy it. From 26.4, RenderPearl rejects
 * sampling a render pass attachment even when the OpenGL driver supports a texture barrier.
 */
final class TextureBarrier {
    private TextureBarrier() {
    }

    static Runnable find() {
        //? if >=26.4 {
        /*Luminel.LOGGER.info("The light pass copies the main color because RenderPearl forbids sampling its target");
        return null;
        *///?} else {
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
            Luminel.LOGGER.info("The light pass's main color is copied: the driver has no texture barrier");
        } else {
            Luminel.LOGGER.info("The light pass's main color is read in place behind {} texture barrier", which);
        }
        return barrier;
        //?}
    }

    static Runnable none(String backend) {
        Luminel.LOGGER.info("The light pass's main color is copied: the device is {}'s", backend);
        return null;
    }
}
