package dev.luminel.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.LightKind;
import dev.luminel.render.LightsTexture;
import dev.luminel.render.ShaderPackLights;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/**
 * The backend by which a shader pack declaring Luminel's contract draws the lights itself: available while the pack
 * declares it, drawing every kind of light inside the pack, it writes each frame's lights into the texture with the
 * magic and a frame number one more each frame, and taken over by another backend it leaves the texture without the
 * magic, so that the pack draws none of the lights twice; a texture it never wrote it leaves alone.
 */
class ShaderPackBackendTest {
    private static final Vec3 CAMERA = new Vec3(10.5, 64, -3.5);
    private final Uploads texture = new Uploads();
    private boolean declares = true;
    private final ShaderPackBackend backend = new ShaderPackBackend(() -> declares, texture);

    @Test
    void itIsAvailableWhileThePackDeclaresTheContractAndDrawsInsideThePack() {
        assertTrue(backend.available());
        declares = false;
        assertFalse(backend.available());
        assertTrue(backend.capabilities().insideShaderPack());
        assertEquals("shaderpack", backend.id());
        assertEquals(ShaderPackLights.MAX_LIGHTS, backend.maxLights());
        assertEquals(LightKind.all(), backend.kinds(), "spot lights too, with their cones");
    }

    @Test
    void eachFrameItWritesTheLightsWithTheMagicAndTheNextFrameNumber() {
        backend.draw(frame(), List.of(light(0, 0, -5)));
        backend.draw(frame(), List.of(light(0, 0, -5), light(1, 0, -5)));
        assertEquals(2, texture.uploads.size());
        assertEquals(ShaderPackLights.MAGIC, texture.word(1, ShaderPackLights.AT_MAGIC));
        assertEquals(2, texture.word(1, ShaderPackLights.AT_COUNT));
        assertEquals(0, texture.word(0, ShaderPackLights.AT_FRAME));
        assertEquals(1, texture.word(1, ShaderPackLights.AT_FRAME));
    }

    @Test
    void takenOverItLeavesTheTextureWithoutTheMagic() {
        backend.draw(frame(), List.of(light(0, 0, -5)));
        backend.release();
        assertEquals(2, texture.uploads.size());
        assertEquals(0, texture.word(1, ShaderPackLights.AT_MAGIC));
        assertEquals(0, texture.word(1, ShaderPackLights.AT_COUNT));
    }

    @Test
    void aTextureNeverWrittenIsLeftAlone() {
        backend.release();
        assertTrue(texture.uploads.isEmpty());
    }

    private static Frame frame() {
        return new Frame(new Matrix4f(), CAMERA, null, null);
    }

    private static DrawnLight light(double x, double y, double z) {
        return new Light(CAMERA.x + x, CAMERA.y + y, CAMERA.z + z);
    }

    /** The texture, keeping a copy of everything uploaded to it. */
    private static final class Uploads implements LightsTexture {
        final List<ByteBuffer> uploads = new ArrayList<>();

        @Override
        public void upload(ByteBuffer contents) {
            ByteBuffer copy = ByteBuffer.allocate(ShaderPackLights.BYTES);
            copy.put(contents.duplicate());
            uploads.add(copy.flip().order(ByteOrder.LITTLE_ENDIAN));
        }

        /** A word of the {@code upload}th upload. */
        int word(int upload, int word) {
            return uploads.get(upload).getInt(word * Integer.BYTES);
        }
    }

    /** A white point light facing every way, reaching eight blocks. */
    private record Light(double x1, double y1, double z1) implements DrawnLight {
        @Override
        public double x2() {
            return x1;
        }

        @Override
        public double y2() {
            return y1;
        }

        @Override
        public double z2() {
            return z1;
        }

        @Override
        public int colour() {
            return 0xFFFFFF;
        }

        @Override
        public float intensity() {
            return 1F;
        }

        @Override
        public float reach() {
            return 8F;
        }

        @Override
        public boolean hasFacing() {
            return false;
        }

        @Override
        public double facingX() {
            return 0;
        }

        @Override
        public double facingY() {
            return 0;
        }

        @Override
        public double facingZ() {
            return 0;
        }

        @Override
        public float fade() {
            return 1F;
        }

        @Override
        public boolean shadows() {
            return false;
        }
    }
}
