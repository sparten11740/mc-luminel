package dev.luminel.render;

import java.nio.ByteBuffer;

/**
 * The texture {@code luminel:lights} as this version holds it, registered in the game's texture manager so a shader
 * pack naming it binds it (docs/shader-packs.md); filled each frame with what {@link ShaderPackLights} writes.
 */
public interface LightsTexture {
    /**
     * Puts {@link ShaderPackLights#BYTES} bytes from the buffer's position into the texture, registering it in the
     * game's texture manager first if it is not yet.
     */
    void upload(ByteBuffer contents);
}
