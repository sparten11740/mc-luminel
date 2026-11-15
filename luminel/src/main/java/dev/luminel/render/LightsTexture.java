package dev.luminel.render;

import java.nio.ByteBuffer;

/**
 * The texture {@code luminel:lights} as this version of the game holds it, registered in its texture manager so that a
 * shader pack naming it in its properties binds it (docs/shader-packs.md): each version's tree makes it, and the
 * shader-pack backend fills it each frame with what {@link ShaderPackLights} writes.
 */
public interface LightsTexture {
    /**
     * Puts the texture's whole contents, {@link ShaderPackLights#BYTES} bytes from the buffer's position, into the
     * texture, registering it in the game's texture manager first if it is not yet.
     */
    void upload(ByteBuffer contents);
}
