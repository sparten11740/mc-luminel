package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.SpotMask;
import dev.luminel.lights.DrawnLight;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * The lights' masks in the frame's block, as the shader reads them ({@code maskShare}): each at its light's place, for
 * a spot light whose image is held alone, and left out of a frame without.
 */
class MaskBlocksTest {
    private static final float CLOSE = 1e-5F;
    private static final int ROW_BYTES = 16;
    private static final int MASKS_AT = LightBlocks.FRAME_BYTES - LightBlocks.MASKS_BYTES;
    private static final int MASKED_AT = MASKS_AT - LightBlocks.MASKED_BYTES;
    /** Where the frame's block holds what the scene holds, as bits. */
    private static final int SCENE_AT = 24;
    private static final Vec3 CAMERA = new Vec3(100.5, 64, -20.25);
    /** A view turned and tilted, so the up is seen to go through it with the aim. */
    private static final Matrix4f VIEW = new Matrix4f().rotationX(0.4F).rotateY(2.5F);
    /** An image 200 wide and 100 high in slot 5. */
    private static final int WIDTH = 200;
    private static final int HEIGHT = 100;
    private static final int PLACE = 5 | WIDTH - 1 << LightBlocks.MASK_WIDTH_SHIFT
        | HEIGHT - 1 << LightBlocks.MASK_HEIGHT_SHIFT;
    private static final SpotMask HELD = SpotMask.of("mymod:held.png").angle(30);
    private static final SpotMask MISSING = SpotMask.of("mymod:missing.png").angle(30);

    private final LightBlocks blocks = new LightBlocks(
        light -> light.mask().texture().equals(HELD.texture()) ? PLACE : LightBlocks.Masks.NOT_HELD);
    private ByteBuffer lights;

    @Test
    void theRowsAndBitsAreTheShaders() throws IOException {
        String glsl = ShaderDeclarations.resource("/assets/luminel/shaders/include/light_blocks.glsl");
        assertTrue(glsl.contains("#define LUMINEL_MASKED_ROW " + MASKED_AT / ROW_BYTES + "\n"));
        assertTrue(glsl.contains("#define LUMINEL_MASKS_ROW " + MASKS_AT / ROW_BYTES + "\n"));
        String share = ShaderDeclarations.resource("/assets/luminel/shaders/include/spot_mask.glsl");
        assertTrue(share.contains(".w >> " + LightBlocks.MASK_OUTSIDE_SHIFT + ") & 255"));
        assertTrue(share.contains("ivec2(" + LightBlocks.MASK_WIDTH_SHIFT + ", " + LightBlocks.MASK_HEIGHT_SHIFT
            + ")) & 255"));
        assertTrue(share.contains("const int LUMINEL_MASK_SLOTS = " + MaskImages.SLOTS_A_ROW + ";"));
        assertTrue(share.contains("const float LUMINEL_MASK_SLOT = " + MaskLevels.SIDE + ".0;"));
        assertTrue(share.contains("const float LUMINEL_MASK_COARSEST = " + (MaskLevels.COUNT - 1) + ".0;"));
    }

    @Test
    void aFrameWithoutAMaskWritesNoneAfterOneWithToo() {
        ByteBuffer plain = frame(List.of(spot(null), spot(MISSING)));
        assertNoMasks(plain);
        ByteBuffer masked = frame(List.of(spot(HELD)));
        assertEquals(1, masked.getInt(MASKED_AT));
        assertNoMasks(frame(List.of(spot(null))));
    }

    private static void assertNoMasks(ByteBuffer frame) {
        assertEquals(0, frame.getInt(SCENE_AT));
        assertEquals(MASKS_AT, frame.position(), "the set alone");
        for (int at = MASKED_AT; at < MASKS_AT; at += Integer.BYTES) {
            assertEquals(0, frame.getInt(at));
        }
    }

    @Test
    void eachMaskLiesAtItsLightsPlaceAmongMany() {
        Beam[] beams = new Beam[70];
        for (int at = 0; at < beams.length; at++) {
            beams[at] = spot(at % 33 == 0 ? HELD.outside(0.5F) : null);
        }
        ByteBuffer frame = frame(List.of(beams));
        assertEquals(1, frame.getInt(MASKED_AT));
        assertEquals(1 << 1, frame.getInt(MASKED_AT + Integer.BYTES), "light 33");
        assertEquals(1 << 2, frame.getInt(MASKED_AT + 2 * Integer.BYTES), "light 66");
        assertEquals(PLACE | 128 << LightBlocks.MASK_OUTSIDE_SHIFT, frame.getInt(MASKS_AT + 33 * ROW_BYTES + 12));
        assertEquals(LightBlocks.FRAME_BYTES, frame.position());
    }

    @Test
    void aLightSwitchedOffAsksForItsImageAheadOfBeingSwitchedOn() {
        ByteBuffer frame = frame(List.of(new Beam(HELD, 0F)));
        assertEquals(1, frame.getInt(MASKED_AT), "written at intensity 0 while in view");
    }

    @Test
    void theUpIsSquareToTheAimInViewSpaceAndOverTheAnglesTangent() {
        ByteBuffer frame = frame(List.of(spot(HELD)));
        Vector3f up = new Vector3f(frame.getFloat(MASKS_AT), frame.getFloat(MASKS_AT + 4),
            frame.getFloat(MASKS_AT + 8));
        Vector3f aim = new Vector3f(lights.getFloat(48), lights.getFloat(52), lights.getFloat(56));
        assertEquals(1 / Math.tan(Math.toRadians(30)), up.length(), CLOSE);
        assertEquals(0, aim.dot(up), CLOSE);
    }

    private ByteBuffer frame(List<Beam> beams) {
        lights = buffer(LightBlocks.LIGHTS_BYTES);
        TiledLights tiled = new TiledLights();
        int count = blocks.writeLights(lights, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, beams,
            LightBlocks.Ends.AS_SET, light -> 0, light -> -1, LightBlocks.Sources.NONE, tiled, new ScreenBounds());
        assertEquals(beams.size(), count, "every light round the camera, in order");
        ByteBuffer frame = buffer(LightBlocks.FRAME_BYTES);
        blocks.writeFrame(frame, 1920, 1080, count, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F, tiled,
            (into, light) -> { }, 0F, new OwnBlocks());
        return frame;
    }

    private static ByteBuffer buffer(int bytes) {
        return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
    }

    private static Beam spot(SpotMask mask) {
        return new Beam(mask, 1F);
    }

    /** A spot light at the camera aimed north, its image's top up. */
    private record Beam(SpotMask mask, float intensity) implements DrawnLight {
        @Override
        public double x1() {
            return CAMERA.x;
        }

        @Override
        public double y1() {
            return CAMERA.y;
        }

        @Override
        public double z1() {
            return CAMERA.z;
        }

        @Override
        public double x2() {
            return CAMERA.x;
        }

        @Override
        public double y2() {
            return CAMERA.y;
        }

        @Override
        public double z2() {
            return CAMERA.z;
        }

        @Override
        public double maskUpY() {
            return 1;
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
            return -1;
        }

        @Override
        public int color() {
            return 0xFFFFFF;
        }

        @Override
        public float reach() {
            return 8F;
        }

        @Override
        public boolean hasFacing() {
            return true;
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
