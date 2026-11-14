package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.luminel.backend.DrawnLight;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * The two uniform blocks every version's renderer writes and every version's shader reads alike: their sizes against
 * the std140 layout the shader declares (a vec2, two ints and a float, rounded to a vec4; four vec4s a light, 256 of
 * them in the 16 KB every GPU allows a block), and what goes where: the screen, the count and the depth conventions,
 * and each light in view space, its ends taken from the camera in doubles, its colour dimmed by its intensity and fade,
 * its facing turned with the view and zero for a light facing every way.
 */
class LightBlocksTest {
    /** How closely a float read back must match, in blocks or colour. */
    private static final float CLOSE = 1e-5F;
    /** A camera far out, as a Sable plot lies, where a float alone could not place a light to the block. */
    private static final Vec3 CAMERA = new Vec3(2.0E7 + 0.5, 64.0, -3.25);
    /** A view turned a quarter about the vertical, so that positions and facings are seen to turn with it. */
    private static final Matrix4f VIEW = new Matrix4f().rotationY((float) Math.toRadians(90));

    @Test
    void theBlocksAreTheSizesTheShaderDeclares() {
        assertEquals(32, LightBlocks.FRAME_BYTES);
        assertEquals(64, LightBlocks.LIGHT_BYTES);
        assertEquals(16 * 1024, LightBlocks.LIGHTS_BYTES);
    }

    @Test
    void theFrameBlockHoldsTheScreenTheCountAndTheDepthConventions() {
        ByteBuffer block = buffer(LightBlocks.FRAME_BYTES);
        LightBlocks.writeFrame(block, 1920, 1080, 7, true, 0F);
        assertEquals(LightBlocks.FRAME_BYTES, block.position());
        assertEquals(1920F, block.getFloat(0));
        assertEquals(1080F, block.getFloat(4));
        assertEquals(7, block.getInt(8));
        assertEquals(1, block.getInt(12));
        assertEquals(0F, block.getFloat(16));
        LightBlocks.writeFrame(block.clear(), 1920, 1080, 7, false, 1F);
        assertEquals(0, block.getInt(12));
        assertEquals(1F, block.getFloat(16));
    }

    @Test
    void eachLightTakesFourVec4s() {
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        LightBlocks.writeLights(block, VIEW, CAMERA, List.of(point(1, 0, 0), point(0, 1, 0), point(0, 0, 1)));
        assertEquals(3 * LightBlocks.LIGHT_BYTES, block.position());
    }

    @Test
    void aSegmentFarOutIsPlacedInViewSpaceFromTheCamera() {
        Light segment = new Light(CAMERA.x + 2, CAMERA.y + 1, CAMERA.z, CAMERA.x + 2, CAMERA.y + 1, CAMERA.z - 4,
            0xFFFFFF, 1F, 6F, new Vector3f(), 1F);
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        LightBlocks.writeLights(block, VIEW, CAMERA, List.of(segment));
        assertVec(VIEW.transformPosition(new Vector3f(2, 1, 0)), block, 0);
        assertEquals(6F, block.getFloat(12));
        assertVec(VIEW.transformPosition(new Vector3f(2, 1, -4)), block, 16);
    }

    @Test
    void theColourCarriesTheIntensityAndFade() {
        Light dimmed = new Light(CAMERA.x, CAMERA.y, CAMERA.z, CAMERA.x, CAMERA.y, CAMERA.z, 0xFF8000, 0.5F, 8F,
            new Vector3f(), 0.5F);
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        LightBlocks.writeLights(block, VIEW, CAMERA, List.of(dimmed));
        assertVec(new Vector3f(0.25F, 0x80 / 255F * 0.25F, 0F), block, 32);
    }

    @Test
    void aFacingTurnsWithTheViewAndALightFacingEveryWayFacesNowhere() {
        Light facing = new Light(CAMERA.x, CAMERA.y, CAMERA.z, CAMERA.x, CAMERA.y, CAMERA.z, 0xFFFFFF, 1F, 8F,
            new Vector3f(1, 0, 0), 1F);
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        LightBlocks.writeLights(block, VIEW, CAMERA, List.of(facing, point(0, 0, 0)));
        assertVec(VIEW.transformDirection(new Vector3f(1, 0, 0)), block, 48);
        assertVec(new Vector3f(), block, LightBlocks.LIGHT_BYTES + 48);
    }

    /** A block's buffer as the renderers hand one over: direct, in the platform's byte order. */
    private static ByteBuffer buffer(int bytes) {
        return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
    }

    /** A white point light facing every way, that far from the camera. */
    private static Light point(double x, double y, double z) {
        return new Light(CAMERA.x + x, CAMERA.y + y, CAMERA.z + z, CAMERA.x + x, CAMERA.y + y, CAMERA.z + z, 0xFFFFFF,
            1F, 8F, new Vector3f(), 1F);
    }

    private static void assertVec(Vector3f expected, ByteBuffer block, int offset) {
        assertEquals(expected.x, block.getFloat(offset), CLOSE);
        assertEquals(expected.y, block.getFloat(offset + 4), CLOSE);
        assertEquals(expected.z, block.getFloat(offset + 8), CLOSE);
    }

    /** A light as a backend is handed it, its facing zero when it faces every way. */
    private record Light(double x1, double y1, double z1, double x2, double y2, double z2, int colour,
        float intensity, float reach, Vector3f facing, float fade) implements DrawnLight {
        @Override
        public boolean hasFacing() {
            return facing.lengthSquared() > 0;
        }

        @Override
        public double facingX() {
            return facing.x;
        }

        @Override
        public double facingY() {
            return facing.y;
        }

        @Override
        public double facingZ() {
            return facing.z;
        }
    }
}
