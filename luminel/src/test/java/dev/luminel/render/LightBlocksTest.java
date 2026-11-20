package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.Ship;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * The uniform blocks every renderer writes and every shader reads: their sizes against the shader's std140 layout, and
 * what goes where, from the frame's header to each light in view space, taken from the camera in doubles, its shadows'
 * entry at the same place, and the quad over the lights' volumes, the lights round the camera first; a writer reused
 * from frame to frame writes as a fresh one would.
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

    /** Shadows' entries that write nothing and keep no mask. */
    private static final LightBlocks.ShadowEntries NO_MASK = (into, light) -> { };

    private final LightBlocks blocks = new LightBlocks();

    @Test
    void theBlocksAreTheSizesTheShaderDeclares() {
        assertEquals(192, LightBlocks.FRAME_BYTES);
        assertEquals(64, LightBlocks.LIGHT_BYTES);
        assertEquals(16 * 1024, LightBlocks.LIGHTS_BYTES);
        assertEquals(32, LightBlocks.QUAD_BYTES);
        assertEquals(48, VisibilityVolumes.ENTRY_BYTES, "two vec4s and an ivec4");
        assertEquals(12 * 1024, VisibilityVolumes.BLOCK_BYTES);
        assertEquals(96, VisibilityVolumes.SHIP_ENTRY_BYTES, "five vec4s and an ivec4");
        assertEquals(12 * 1024, VisibilityVolumes.SHIP_BLOCK_BYTES);
    }

    @Test
    void theFrameBlockHoldsTheScreenTheCountAndTheDepthConventions() {
        ByteBuffer block = buffer(LightBlocks.FRAME_BYTES);
        int scene = LightBlocks.SCENE_FOGGED | LightBlocks.SCENE_MARKED;
        blocks.writeFrame(block, 1920, 1080, 7, true, 0F, true, scene, VIEW, CAMERA, 0.5F, 1F, new TiledLights(),
            NO_MASK);
        assertEquals(LightBlocks.FRAME_BYTES, block.position());
        assertEquals(1920F, block.getFloat(0));
        assertEquals(1080F, block.getFloat(4));
        assertEquals(7, block.getInt(8));
        assertEquals(1, block.getInt(12));
        assertEquals(0F, block.getFloat(16));
        assertEquals(1, block.getInt(20), "a light of the frame has shadows");
        assertEquals(scene, block.getInt(24), "the game's fog lies over the scene, and marked particles");
        blocks.writeFrame(block.clear(), 1920, 1080, 7, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F,
            new TiledLights(), NO_MASK);
        assertEquals(0, block.getInt(12));
        assertEquals(1F, block.getFloat(16));
        assertEquals(0, block.getInt(20), "none has");
        assertEquals(0, block.getInt(24), "a shader pack fogs it its own way, and no particle is marked");
    }

    @Test
    void theFrameBlockTakesViewSpaceBackToTheWorldFromTheCamerasBlock() {
        ByteBuffer block = buffer(LightBlocks.FRAME_BYTES);
        blocks.writeFrame(block, 1920, 1080, 7, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F,
            new TiledLights(), NO_MASK);
        Matrix4f viewToWorld = matrixAt(block, 32);
        Vector3f seen = VIEW.transformPosition(new Vector3f(2, 1, -4));
        assertVec(new Vector3f(2, 1, -4), viewToWorld.transformPosition(seen), "back to the world from the camera");
        assertVec(new Vector3f(0.5F, 0F, 0.75F), block, 96);
    }

    @Test
    void theFrameBlockPlacesTheCameraInTheGameLightGridAndShadesFaces() {
        ByteBuffer block = buffer(LightBlocks.FRAME_BYTES);
        blocks.writeFrame(block, 1920, 1080, 7, false, 1F, false, 0, VIEW, CAMERA, 0.9F, 0.8F,
            new TiledLights(), NO_MASK);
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
        int count = blocks.writeLights(lights, shadows,
            (into, light) -> into.putInt(written.indexOf(light)).position(into.position() + ENTRY_REST), VIEW, CAMERA,
            written, light -> OPEN_SKY, light -> -1, new TiledLights());
        assertEquals(2, count);
        assertEquals(2 * VisibilityVolumes.ENTRY_BYTES, shadows.position(), "none for the light behind the camera");
        assertEquals(1, shadows.getInt(0), "the light round the camera first, as in the lights' block");
        assertEquals(0, shadows.getInt(VisibilityVolumes.ENTRY_BYTES));
        assertEquals(LightBlocks.OPEN_CONE_COSINE, lights.getFloat(28), "a point's inner cone open all round");
        assertEquals(LightBlocks.OPEN_CONE_COSINE, lights.getFloat(60), "and its outer cone");
    }

    @Test
    void theLightsRoundTheCameraAreWrittenInTheOrderTheShadowsEntriesPutThemIn() {
        List<Light> written = List.of(point(20, 0, 0), point(0, 1, 0), point(1, 0, 0));
        LightBlocks.ShadowEntries swapping = new LightBlocks.ShadowEntries() {
            @Override
            public void write(ByteBuffer into, DrawnLight light) {
                into.putInt(written.indexOf(light)).position(into.position() + ENTRY_REST);
            }

            @Override
            public void order(List<? extends DrawnLight> lights, int[] roundCamera, int count) {
                assertEquals(2, count, "the two reaching round the camera");
                int first = roundCamera[0];
                roundCamera[0] = roundCamera[1];
                roundCamera[1] = first;
            }
        };
        ByteBuffer shadows = buffer(VisibilityVolumes.BLOCK_BYTES);
        blocks.writeLights(buffer(LightBlocks.LIGHTS_BYTES), shadows, swapping, VIEW, CAMERA, written,
            light -> OPEN_SKY, light -> 0, new TiledLights());
        assertEquals(2, shadows.getInt(0), "the second round the camera first, as ordered");
        assertEquals(1, shadows.getInt(VisibilityVolumes.ENTRY_BYTES));
        assertEquals(0, shadows.getInt(2 * VisibilityVolumes.ENTRY_BYTES), "then the light its tile lists");
    }

    @Test
    void aLightAboardAShipIsMarkedSoTheShaderTakesTheLightItHangsIn() {
        Ship ship = new Ship(UUID.randomUUID(), 0, 0, 0, 1, 1, 1, new Matrix4d());
        ByteBuffer block = lightsRoundTheCamera(List.of(point(1, 0, 0), point(0, 1, 0).aboard(ship)), light -> 37);
        assertEquals(37F, block.getFloat(44), "the lightmap texel where a light in the world hangs");
        assertEquals(37F + 256F, block.getFloat(LightBlocks.LIGHT_BYTES + 44), "256 more for one aboard a ship");
    }

    @Test
    void aLightStandingInIsMarkedWithHowFarItStandsIn() {
        List<Light> lights = List.of(point(1, 0, 0), point(0, 1, 0), point(0, 0, 1), point(1, 1, 0));
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        blocks.writeLights(block, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, lights,
            light -> 37, light -> (lights.indexOf(light) - 1) * 0.5, new TiledLights());
        int fullStrength = (LightBlocks.STAND_IN_STEPS + 1) * LightBlocks.STAND_IN_STRENGTH_STEPS;
        assertEquals(37F, block.getFloat(44), "not placed standing in");
        assertEquals(37F + 512F * (1 + fullStrength), block.getFloat(LightBlocks.LIGHT_BYTES + 44),
            "placed so, nothing taken over yet, at full strength");
        assertEquals(37F + 512F * (1 + 32 + fullStrength), block.getFloat(2 * LightBlocks.LIGHT_BYTES + 44),
            "half way, 32 steps more");
        assertEquals(37F + 512F * (1 + 63 + fullStrength), block.getFloat(3 * LightBlocks.LIGHT_BYTES + 44),
            "wholly, all 63");
    }

    @Test
    void theStandInMarksAreTheShadersSteps() throws IOException {
        String lighting = lightingGlsl();
        assertTrue(lighting.contains("const int LUMINEL_STANDS_IN = 2 * LUMINEL_ABOARD_SHIP;"));
        assertTrue(lighting.contains("const int LUMINEL_STAND_IN_STEPS = " + LightBlocks.STAND_IN_STEPS + ";"));
        assertTrue(lighting.contains("const int LUMINEL_STAND_IN_STRENGTH_STEPS = "
            + LightBlocks.STAND_IN_STRENGTH_STEPS + ";"));
    }

    /** The shader's lighting maths as the jar holds it. */
    private String lightingGlsl() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/assets/luminel/shaders/include/lighting.glsl")) {
            assertNotNull(in, "lighting.glsl is in the jar");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void theFalloffIsTheShaders() throws IOException {
        String lighting = lightingGlsl();
        assertTrue(lighting.contains("const float LUMINEL_DISTANCE_FALLOFF = " + LightBlocks.DISTANCE_FALLOFF + ";"),
            "the falloff Veil's lights are matched to is the shader's");
    }

    @Test
    void aLightStandingInIsMarkedWithItsStrengthWithoutItsFadeHeldToOne() {
        Ship ship = new Ship(UUID.randomUUID(), 0, 0, 0, 1, 1, 1, new Matrix4d());
        List<Light> lights = List.of(
            new Light(CAMERA.x + 1, CAMERA.y, CAMERA.z, CAMERA.x + 1, CAMERA.y, CAMERA.z, 0xFF8000, 0.5F, 8F,
                new Vector3f(), 0.25F),
            new Light(CAMERA.x, CAMERA.y + 1, CAMERA.z, CAMERA.x, CAMERA.y + 1, CAMERA.z, 0x804000, 3F, 8F,
                new Vector3f(), 1F).aboard(ship));
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        blocks.writeLights(block, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, lights,
            light -> 255, light -> 1.0, new TiledLights());
        int steps = LightBlocks.STAND_IN_STEPS + 1;
        assertEquals(255F + 512F * (1 + 63 + steps * 128), block.getFloat(44), "half strength, its fade left out");
        assertEquals(255F + 256F + 512F * (1 + 63 + steps * LightBlocks.STAND_IN_STRENGTH_STEPS),
            block.getFloat(LightBlocks.LIGHT_BYTES + 44), "past full held to it, aboard a ship: the most, still exact");
    }

    @Test
    void aWriterKeptFromFrameToFrameWritesEachFrameAsAFreshOneWould() {
        List<Light> first = List.of(point(20, 0, 0), point(0, 1, 0), point(-20, 0, 0), point(20, 0, 5));
        List<Light> second = List.of(point(-20, 0, 0), point(1, 0, 0), point(20, 2, 0));
        ByteBuffer kept = buffer(LightBlocks.LIGHTS_BYTES);
        TiledLights keptTiles = new TiledLights();
        writeWith(blocks, kept, keptTiles, first);
        assertEquals(2, writeWith(blocks, kept.clear(), keptTiles, second));
        ByteBuffer fresh = buffer(LightBlocks.LIGHTS_BYTES);
        TiledLights freshTiles = new TiledLights();
        assertEquals(2, writeWith(new LightBlocks(), fresh, freshTiles, second));
        assertEquals(fresh.flip(), kept.flip(), "the lights' block");
        assertEquals(texture(freshTiles), texture(keptTiles), "the tiles");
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
    void theColourCarriesTheIntensityFadeAndBrightness() {
        Light dimmed = new Light(CAMERA.x, CAMERA.y, CAMERA.z, CAMERA.x, CAMERA.y, CAMERA.z, 0xFF8000, 0.5F, 8F,
            new Vector3f(), 0.5F);
        ByteBuffer block = lightsRoundTheCamera(List.of(dimmed));
        float strength = 0.25F * LightBlocks.BRIGHTNESS;
        assertVec(new Vector3f(strength, 0x80 / 255F * strength, 0F), block, 32);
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
        TiledLights tiled = new TiledLights();
        assertEquals(1, write(buffer(LightBlocks.LIGHTS_BYTES), tiled, List.of(spot), light -> OPEN_SKY));
        ByteBuffer volumes = buffer(LightBlocks.QUAD_BYTES);
        tiled.writeQuad(volumes);
        LightVolume cone = new LightVolume();
        cone.measureCone(VIEW.transformPosition(new Vector3f(20, 0, 0)), VIEW.transformDirection(down), 8F,
            (float) Math.toRadians(25));
        assertEquals(cone.leastX(), volumes.getFloat(0), CLOSE);
        assertEquals(cone.mostY(), volumes.getFloat(12), CLOSE);
        assertEquals(cone.depth(), volumes.getFloat(16), CLOSE);
    }

    @Test
    void aLightAheadIsDrawnWithAQuadOverItsVolumeAndALightBehindTheCameraIsLeftOut() {
        Light ahead = point(20, 0, 0);
        Light behind = point(-20, 0, 0);
        ByteBuffer lights = buffer(LightBlocks.LIGHTS_BYTES);
        TiledLights tiled = new TiledLights();
        assertEquals(1, write(lights, tiled, List.of(behind, ahead), light -> OPEN_SKY));
        assertEquals(LightBlocks.LIGHT_BYTES, lights.position());
        Vector3f aheadInView = VIEW.transformPosition(new Vector3f(20, 0, 0));
        assertVec(aheadInView, lights, 0);
        LightVolume volume = new LightVolume();
        volume.measure(aheadInView, aheadInView, 8F);
        ByteBuffer quad = buffer(LightBlocks.QUAD_BYTES);
        tiled.writeQuad(quad);
        assertEquals(LightBlocks.QUAD_BYTES, quad.position());
        assertEquals(volume.leastX(), quad.getFloat(0), CLOSE);
        assertEquals(volume.leastY(), quad.getFloat(4), CLOSE);
        assertEquals(volume.mostX(), quad.getFloat(8), CLOSE);
        assertEquals(volume.mostY(), quad.getFloat(12), CLOSE);
        assertEquals(volume.depth(), quad.getFloat(16), CLOSE);
        assertEquals(0F, quad.getFloat(20), "a light ahead covers part of the screen");
        assertEquals(1F, quad.getFloat(24), "a quad to draw");
    }

    @Test
    void theLightsRoundTheCameraComeFirstAndTheQuadCoversTheWholeScreen() {
        Light ahead = point(20, 0, 0);
        Light above = point(0, 1, 0);
        Light before = point(1, 0, 0);
        ByteBuffer lights = buffer(LightBlocks.LIGHTS_BYTES);
        TiledLights tiled = new TiledLights();
        assertEquals(3, write(lights, tiled, List.of(ahead, above, before), light -> OPEN_SKY));
        assertVec(VIEW.transformPosition(new Vector3f(0, 1, 0)), lights, 0);
        assertVec(VIEW.transformPosition(new Vector3f(1, 0, 0)), lights, LightBlocks.LIGHT_BYTES);
        assertVec(VIEW.transformPosition(new Vector3f(20, 0, 0)), lights, 2 * LightBlocks.LIGHT_BYTES);
        ByteBuffer quad = buffer(LightBlocks.QUAD_BYTES);
        tiled.writeQuad(quad);
        assertEquals(1F, quad.getFloat(20), "a light round the camera has the quad cover the whole screen");
        ByteBuffer frame = buffer(LightBlocks.FRAME_BYTES);
        blocks.writeFrame(frame, 1920, 1080, 3, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F, tiled, NO_MASK);
        assertEquals(LightBlocks.FRAME_BYTES, frame.position());
        assertEquals(2, frame.getInt(LightBlocks.FRAME_BYTES - 24), "how many lights reach round the camera");
    }

    /** The lights' block as written, of lights that each reach round the camera, so that they keep their order. */
    private static ByteBuffer lightsRoundTheCamera(List<Light> lights) {
        return lightsRoundTheCamera(lights, light -> OPEN_SKY);
    }

    /** The same, each light hanging in the game's light that function gives its lightmap texel. */
    private static ByteBuffer lightsRoundTheCamera(List<Light> lights, ToIntFunction<DrawnLight> gameLight) {
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        assertEquals(lights.size(), write(block, new TiledLights(), lights, gameLight));
        return block;
    }

    /**
     * Writes the lights from the test's view and lays them out in {@code tiled}, their entries in a shadows' block of
     * their own that the test leaves unread, each entry left as a gap of its size.
     */
    private static int write(ByteBuffer lights, TiledLights tiled, List<Light> written,
        ToIntFunction<? super DrawnLight> gameLight) {
        return new LightBlocks().writeLights(lights, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, written,
            gameLight, light -> -1, tiled);
    }

    /** Writes the lights from the test's view with that writer, in open sky, as {@link #write} does. */
    private static int writeWith(LightBlocks writer, ByteBuffer lights, TiledLights tiled, List<Light> written) {
        return writer.writeLights(lights, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, written,
            light -> OPEN_SKY, light -> -1, tiled);
    }

    /** The tiles' texture as written. */
    private static ByteBuffer texture(TiledLights tiled) {
        ByteBuffer texels = ByteBuffer.allocate(TiledLights.BYTES);
        tiled.writeTexture(texels);
        return texels.flip();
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
