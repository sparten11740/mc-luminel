package dev.luminel.backend;

import dev.luminel.api.Light;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.LightKind;
import dev.luminel.render.LightsTexture;
import dev.luminel.render.ShaderPackLights;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * The backend by which a shader pack lights its world with Luminel's lights itself, inside its own lighting, before its
 * fog, bloom and tone mapping (docs/shader-packs.md): available while the pack in use declares the contract, it draws
 * nothing into the game's picture but writes each frame's lights into the texture {@code luminel:lights}, before the
 * level is drawn, for the pack to read as it lights each surface. It stays up under a shader pack whatever the
 * player's setting for drawing over packs, and once another backend takes over it leaves the texture without its
 * magic, so that the pack draws none of the lights twice.
 */
public final class ShaderPackBackend implements Backend {
    /** The backend's id, as the status names it. */
    public static final String ID = "shaderpack";

    private final BooleanSupplier packDeclares;
    private final LightsTexture texture;
    private final ShaderPackLights packing = new ShaderPackLights();
    /** The texture's contents as they go to the GPU, written in full each frame. */
    private final ByteBuffer contents = ByteBuffer.allocateDirect(ShaderPackLights.BYTES)
        .order(ByteOrder.nativeOrder());
    /** How many frames it has written, which numbers the next in the texture's header. */
    private int frames;
    /** How many lights the last frame wrote into the texture, for the status. */
    private int written;

    /**
     * Writes into {@code texture} while {@code packDeclares} says the shader pack in use declares the contract (names
     * the texture in its properties).
     */
    public ShaderPackBackend(BooleanSupplier packDeclares, LightsTexture texture) {
        this.packDeclares = packDeclares;
        this.texture = texture;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return packDeclares.getAsBoolean();
    }

    @Override
    public int maxLights() {
        return ShaderPackLights.MAX_LIGHTS;
    }

    /**
     * Points and segments: the texture's lights carry no cone (docs/shader-packs.md), so a pack could draw a spot light
     * only shining every way, and a mod keeps its own fallback for spot lights instead.
     */
    @Override
    public Set<Class<? extends Light>> kinds() {
        return LightKind.stretches();
    }

    @Override
    public Capabilities capabilities() {
        return Capabilities.PLAIN.andInsideShaderPack();
    }

    @Override
    public void draw(Frame frame, List<? extends DrawnLight> lights) {
        contents.clear();
        written = packing.write(contents, frame.modelView(), frame.cameraPos(), lights, frames++);
        texture.upload(contents);
    }

    @Override
    public String report() {
        return "lights handed to the shader pack " + written;
    }

    /** Leaves the texture without its magic, once it has been written at all, so that the pack draws none of it. */
    @Override
    public void release() {
        if (frames == 0) {
            return;
        }
        contents.clear();
        ShaderPackLights.writeNone(contents);
        texture.upload(contents);
        written = 0;
    }
}
