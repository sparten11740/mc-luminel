package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Ship;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * The uniform blocks every version's renderer writes and every version's shader reads alike: their sizes against the
 * std140 layout the shader declares (a vec2, two ints and a float, padded to a vec4, then a mat4 and a vec3; four
 * vec4s a light, 256 of them in the 16 KB every GPU allows a block; two vec4s a light's volume), and what goes where:
 * the screen, the count and the depth conventions, the view's inverse and where in its block the camera is, each light
 * in view space, its ends taken from the camera in doubles, its colour dimmed by its intensity and fade beside the
 * game's light where it hangs, its facing turned with the view and zero for a light facing every way, a spot light's
 * cones as cosines beside its second end and its facing, its aim, and every other light's open all round, each light's
 * volume and its shadows' entry in the same place as the light, a spot light's volume held by its cone, the lights
 * round the camera first, sharing one quad, and a light wholly behind the camera left out of all of them.
 */
class LightBlocksTest {
    /** How closely a float read back must match, in blocks or colour. */
    private static final float CLOSE = 1e-5F;
    /** A camera far out, as a Sable plot lies, where a float alone could not place a light to the block. */
    private static final Vec3 CAMERA = new Vec3(2.0E7 + 0.5, 64.0, -3.25);
    /** A view turned a quarter about the vertical, so that positions and facings are seen to turn with it. */
    private static final Matrix4f VIEW = new Matrix4f().rotationY((float) Math.toRadians(90));
    /** The bytes of a light's shadows' entry after its first int. */
    private static final int ENTRY_REST = VisibilityVolumes.ENTRY_BYTES - Integer.BYTES;
    /** The game's light the lights hang in unless a test says otherwise: open sky, no block light. */
    private static final int OPEN_SKY = GameLight.LEVELS - 1;

    @Test
    void theBlocksAreTheSizesTheShaderDeclares() {
        assertEquals(128, LightBlocks.FRAME_BYTES);
        assertEquals(64, LightBlocks.LIGHT_BYTES);
        assertEquals(16 * 1024, LightBlocks.LIGHTS_BYTES);
        assertEquals(32, LightBlocks.VOLUME_BYTES);
        assertEquals(8 * 1024, LightBlocks.VOLUMES_BYTES);
        assertEquals(48, VisibilityVolumes.ENTRY_BYTES, "two vec4s and an ivec4");
        assertEquals(12 * 1024, VisibilityVolumes.BLOCK_BYTES);
        assertEquals(96, VisibilityVolumes.SHIP_ENTRY_BYTES, "five vec4s and an ivec4");
        assertEquals(12 * 1024, VisibilityVolumes.SHIP_BLOCK_BYTES);
    }

    @Test
    void theFrameBlockHoldsTheScreenTheCountAndTheDepthConventions() {
        ByteBuffer block = buffer(LightBlocks.FRAME_BYTES);
        LightBlocks.writeFrame(block, 1920, 1080, 7, true, 0F, VIEW, CAMERA, 0.5F, 1F);
        assertEquals(LightBlocks.FRAME_BYTES, block.position());
        assertEquals(1920F, block.getFloat(0));
        assertEquals(1080F, block.getFloat(4));
        assertEquals(7, block.getInt(8));
        assertEquals(1, block.getInt(12));
        assertEquals(0F, block.getFloat(16));
        LightBlocks.writeFrame(block.clear(), 1920, 1080, 7, false, 1F, VIEW, CAMERA, 0.5F, 1F);
        assertEquals(0, block.getInt(12));
        assertEquals(1F, block.getFloat(16));
    }

    @Test
    void theFrameBlockTakesViewSpaceBackToTheWorldFromTheCamerasBlock() {
        ByteBuffer block = buffer(LightBlocks.FRAME_BYTES);
        LightBlocks.writeFrame(block, 1920, 1080, 7, false, 1F, VIEW, CAMERA, 0.5F, 1F);
        Matrix4f viewToWorld = matrixAt(block, 32);
        Vector3f seen = VIEW.transformPosition(new Vector3f(2, 1, -4));
        assertVec(new Vector3f(2, 1, -4), viewToWorld.transformPosition(seen), "back to the world from the camera");
        assertVec(new Vector3f(0.5F, 0F, 0.75F), block, 96);
    }

    @Test
    void theFrameBlockPlacesTheCameraInTheGameLightGridAndShadesFaces() {
        ByteBuffer block = buffer(LightBlocks.FRAME_BYTES);
        LightBlocks.writeFrame(block, 1920, 1080, 7, false, 1F, VIEW, CAMERA, 0.9F, 0.8F);
        assertEquals(0.9F, block.getFloat(108), "facing down, beside where in its block the camera is");
        assertVec(new Vector3f(0F, 64F, 124F), block, 112);
        assertEquals(0.8F, block.getFloat(124), "facing up, beside the camera's block in the grid");
    }

    @Test
    void eachLightsShadowsEntrySitsInTheLightsPlace() {
        Light ahead = point(20, 0, 0);
        Light above = point(0, 1, 0);
        Light behind = point(-20, 0, 0);
        ByteBuffer lights = buffer(LightBlocks.LIGHTS_BYTES);
        ByteBuffer shadows = buffer(VisibilityVolumes.BLOCK_BYTES);
        List<Light> written = List.of(ahead, above, behind);
        int count = LightBlocks.writeLightsAndVolumes(lights, buffer(LightBlocks.VOLUMES_BYTES), shadows,
            (into, light) -> into.putInt(written.indexOf(light)).position(into.position() + ENTRY_REST), VIEW, CAMERA,
            written, light -> OPEN_SKY);
        assertEquals(2, count);
        assertEquals(2 * VisibilityVolumes.ENTRY_BYTES, shadows.position(), "none for the light behind the camera");
        assertEquals(1, shadows.getInt(0), "the light round the camera first, as in the lights' block");
        assertEquals(0, shadows.getInt(VisibilityVolumes.ENTRY_BYTES));
        assertEquals(LightBlocks.OPEN_CONE_COSINE, lights.getFloat(28), "a point's inner cone open all round");
        assertEquals(LightBlocks.OPEN_CONE_COSINE, lights.getFloat(60), "and its outer cone");
    }

    @Test
    void aLightAboardAShipIsMarkedSoTheShaderTakesTheLightItHangsIn() {
        Ship ship = new Ship(UUID.randomUUID(), 0, 0, 0, 1, 1, 1, new Matrix4d());
        ByteBuffer block = lightsRoundTheCamera(List.of(point(1, 0, 0), point(0, 1, 0).aboard(ship)), light -> 37);
        assertEquals(37F, block.getFloat(44), "the lightmap texel where a light in the world hangs");
        assertEquals(37F + 256F, block.getFloat(LightBlocks.LIGHT_BYTES + 44), "256 more for one aboard a ship");
    }

    @Test
    void eachLightTakesFourVec4s() {
        ByteBuffer block = lightsRoundTheCamera(List.of(point(1, 0, 0), point(0, 1, 0), point(0, 0, 1)));
        assertEquals(3 * LightBlocks.LIGHT_BYTES, block.position());
    }

    @Test
    void aSegmentFarOutIsPlacedInViewSpaceFromTheCamera() {
        Light segment = new Light(CAMERA.x + 2, CAMERA.y + 1, CAMERA.z, CAMERA.x + 2, CAMERA.y + 1, CAMERA.z - 4,
            0xFFFFFF, 1F, 6F, new Vector3f(), 1F);
        ByteBuffer block = lightsRoundTheCamera(List.of(segment));
        assertVec(VIEW.transformPosition(new Vector3f(2, 1, 0)), block, 0);
        assertEquals(6F, block.getFloat(12));
        assertVec(VIEW.transformPosition(new Vector3f(2, 1, -4)), block, 16);
    }

    @Test
    void theColourCarriesTheIntensityAndFade() {
        Light dimmed = new Light(CAMERA.x, CAMERA.y, CAMERA.z, CAMERA.x, CAMERA.y, CAMERA.z, 0xFF8000, 0.5F, 8F,
            new Vector3f(), 0.5F);
        ByteBuffer block = lightsRoundTheCamera(List.of(dimmed));
        assertVec(new Vector3f(0.25F, 0x80 / 255F * 0.25F, 0F), block, 32);
    }

    @Test
    void eachLightCarriesTheGameLightWhereItHangsBesideItsColour() {
        int torchLit = 12 * GameLight.LEVELS;
        ByteBuffer block = lightsRoundTheCamera(List.of(point(1, 0, 0), point(0, 1, 0)),
            light -> light.x1() > CAMERA.x ? torchLit : OPEN_SKY);
        assertEquals(torchLit, block.getFloat(44), "block light 12 and no sky light");
        assertEquals(OPEN_SKY, block.getFloat(LightBlocks.LIGHT_BYTES + 44), "the open sky and no block light");
    }

    @Test
    void aFacingTurnsWithTheViewAndALightFacingEveryWayFacesNowhere() {
        Light facing = new Light(CAMERA.x, CAMERA.y, CAMERA.z, CAMERA.x, CAMERA.y, CAMERA.z, 0xFFFFFF, 1F, 8F,
            new Vector3f(1, 0, 0), 1F);
        ByteBuffer block = lightsRoundTheCamera(List.of(facing, point(0, 0, 0)));
        assertVec(VIEW.transformDirection(new Vector3f(1, 0, 0)), block, 48);
        assertVec(new Vector3f(), block, LightBlocks.LIGHT_BYTES + 48);
    }

    @Test
    void aSpotLightCarriesTheCosinesOfItsConesBesideItsSecondEndAndItsAim() {
        Light spot = new Light(CAMERA.x, CAMERA.y, CAMERA.z, CAMERA.x, CAMERA.y, CAMERA.z, 0xFFFFFF, 1F, 8F,
            new Vector3f(1, 0, 0), 1F, false, (float) Math.toRadians(20), (float) Math.toRadians(30));
        ByteBuffer block = lightsRoundTheCamera(List.of(spot));
        assertEquals((float) Math.cos(Math.toRadians(20)), block.getFloat(28), CLOSE);
        assertVec(VIEW.transformDirection(new Vector3f(1, 0, 0)), block, 48);
        assertEquals((float) Math.cos(Math.toRadians(30)), block.getFloat(60), CLOSE);
    }

    @Test
    void aSpotLightsVolumeIsHeldByItsCone() {
        Vector3f down = new Vector3f(0, -1, 0);
        Light spot = new Light(CAMERA.x + 20, CAMERA.y, CAMERA.z, CAMERA.x + 20, CAMERA.y, CAMERA.z, 0xFFFFFF, 1F, 8F,
            down, 1F, false, 0F, (float) Math.toRadians(25));
        ByteBuffer volumes = buffer(LightBlocks.VOLUMES_BYTES);
        assertEquals(1, write(buffer(LightBlocks.LIGHTS_BYTES), volumes, List.of(spot), light -> OPEN_SKY));
        LightVolume cone = new LightVolume();
        cone.measureCone(VIEW.transformPosition(new Vector3f(20, 0, 0)), VIEW.transformDirection(down), 8F,
            (float) Math.toRadians(25));
        assertEquals(cone.leastX(), volumes.getFloat(0), CLOSE);
        assertEquals(cone.mostY(), volumes.getFloat(12), CLOSE);
        assertEquals(cone.depth(), volumes.getFloat(16), CLOSE);
    }

    @Test
    void eachVolumeSitsBesideItsLightAndALightBehindTheCameraIsLeftOut() {
        Light ahead = point(20, 0, 0);
        Light behind = point(-20, 0, 0);
        ByteBuffer lights = buffer(LightBlocks.LIGHTS_BYTES);
        ByteBuffer volumes = buffer(LightBlocks.VOLUMES_BYTES);
        assertEquals(1, write(lights, volumes, List.of(behind, ahead), light -> OPEN_SKY));
        assertEquals(LightBlocks.LIGHT_BYTES, lights.position());
        assertEquals(LightBlocks.VOLUME_BYTES, volumes.position());
        Vector3f aheadInView = VIEW.transformPosition(new Vector3f(20, 0, 0));
        assertVec(aheadInView, lights, 0);
        LightVolume volume = new LightVolume();
        volume.measure(aheadInView, aheadInView, 8F);
        assertEquals(volume.leastX(), volumes.getFloat(0), CLOSE);
        assertEquals(volume.leastY(), volumes.getFloat(4), CLOSE);
        assertEquals(volume.mostX(), volumes.getFloat(8), CLOSE);
        assertEquals(volume.mostY(), volumes.getFloat(12), CLOSE);
        assertEquals(volume.depth(), volumes.getFloat(16), CLOSE);
        assertEquals(0F, volumes.getFloat(20), "a light ahead covers part of the screen");
        assertEquals(1F, volumes.getFloat(24), "a light ahead lights only itself");
    }

    @Test
    void theLightsRoundTheCameraComeFirstAndShareTheFirstOnesQuad() {
        Light ahead = point(20, 0, 0);
        Light above = point(0, 1, 0);
        Light before = point(1, 0, 0);
        ByteBuffer lights = buffer(LightBlocks.LIGHTS_BYTES);
        ByteBuffer volumes = buffer(LightBlocks.VOLUMES_BYTES);
        assertEquals(3, write(lights, volumes, List.of(ahead, above, before), light -> OPEN_SKY));
        assertVec(VIEW.transformPosition(new Vector3f(0, 1, 0)), lights, 0);
        assertVec(VIEW.transformPosition(new Vector3f(1, 0, 0)), lights, LightBlocks.LIGHT_BYTES);
        assertVec(VIEW.transformPosition(new Vector3f(20, 0, 0)), lights, 2 * LightBlocks.LIGHT_BYTES);
        assertEquals(1F, volumes.getFloat(20), "the first light round the camera covers the whole screen");
        assertEquals(2F, volumes.getFloat(24), "and lights both lights round the camera");
        assertEquals(1F, volumes.getFloat(LightBlocks.VOLUME_BYTES + 20));
        assertEquals(0F, volumes.getFloat(LightBlocks.VOLUME_BYTES + 24), "the second's own quad lights none");
        assertEquals(1F, volumes.getFloat(2 * LightBlocks.VOLUME_BYTES + 24), "the light ahead lights itself");
    }

    /**
     * The lights' block as written beside their volumes, of lights that each reach round the camera, so that they
     * share the quad over the whole screen and keep their order.
     */
    private static ByteBuffer lightsRoundTheCamera(List<Light> lights) {
        return lightsRoundTheCamera(lights, light -> OPEN_SKY);
    }

    /** The same, each light hanging in the game's light that function gives its lightmap texel. */
    private static ByteBuffer lightsRoundTheCamera(List<Light> lights, ToIntFunction<DrawnLight> gameLight) {
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        assertEquals(lights.size(), write(block, buffer(LightBlocks.VOLUMES_BYTES), lights, gameLight));
        return block;
    }

    /**
     * Writes the lights and their volumes from the test's view, their entries in a shadows' block of their own that
     * the test leaves unread, each entry left as a gap of its size.
     */
    private static int write(ByteBuffer lights, ByteBuffer volumes, List<Light> written,
        ToIntFunction<? super DrawnLight> gameLight) {
        return LightBlocks.writeLightsAndVolumes(lights, volumes, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, written,
            gameLight);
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

    /** A mat4 as std140 lays it out in a block from that byte, a column after another. */
    private static Matrix4f matrixAt(ByteBuffer block, int offset) {
        float[] m = new float[16];
        for (int at = 0; at < m.length; at++) {
            m[at] = block.getFloat(offset + at * Float.BYTES);
        }
        return new Matrix4f(m[0], m[1], m[2], m[3], m[4], m[5], m[6], m[7], m[8], m[9], m[10], m[11], m[12], m[13],
            m[14], m[15]);
    }

    private static void assertVec(Vector3f expected, Vector3f actual, String what) {
        assertEquals(expected.x, actual.x, CLOSE, what);
        assertEquals(expected.y, actual.y, CLOSE, what);
        assertEquals(expected.z, actual.z, CLOSE, what);
    }

    private static void assertVec(Vector3f expected, ByteBuffer block, int offset) {
        assertEquals(expected.x, block.getFloat(offset), CLOSE);
        assertEquals(expected.y, block.getFloat(offset + 4), CLOSE);
        assertEquals(expected.z, block.getFloat(offset + 8), CLOSE);
    }

    /**
     * A light as a backend is handed it, its facing zero when it faces every way, its cones' angles in radians open all
     * round but for a spot light.
     */
    private record Light(double x1, double y1, double z1, double x2, double y2, double z2, int colour,
        float intensity, float reach, Vector3f facing, float fade, boolean shadows, float coneInner, float coneOuter,
        Ship ship) implements DrawnLight {
        /** A light without shadows or a cone, in the world. */
        Light(double x1, double y1, double z1, double x2, double y2, double z2, int colour, float intensity,
            float reach, Vector3f facing, float fade) {
            this(x1, y1, z1, x2, y2, z2, colour, intensity, reach, facing, fade, false, OPEN_CONE, OPEN_CONE);
        }

        /** A light in the world. */
        Light(double x1, double y1, double z1, double x2, double y2, double z2, int colour, float intensity,
            float reach, Vector3f facing, float fade, boolean shadows, float coneInner, float coneOuter) {
            this(x1, y1, z1, x2, y2, z2, colour, intensity, reach, facing, fade, shadows, coneInner, coneOuter, null);
        }

        /** The same light aboard a ship. */
        Light aboard(Ship aboard) {
            return new Light(x1, y1, z1, x2, y2, z2, colour, intensity, reach, facing, fade, shadows, coneInner,
                coneOuter, aboard);
        }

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
