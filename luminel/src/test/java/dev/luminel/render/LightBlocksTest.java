package dev.luminel.render;

import static dev.luminel.render.LightBlocks.Ends.AS_SET;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.BlockBox;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.Ship;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;

/**
 * The uniform blocks every renderer writes and every shader reads: their sizes against the shader's std140 layout, and
 * what goes where, from the frame's header to each light in view space, taken from the camera in doubles, its shadows'
 * entry at the same place, and the quad over the lights' volumes, the lights round the camera first, the rest nearest
 * first; a writer reused from frame to frame writes as a fresh one would.
 */
class LightBlocksTest {
    /** A row of the frame's block in bytes: an ivec4. */
    private static final int ROW_BYTES = 16;
    /** How closely a float read back must match, in blocks or color. */
    private static final float CLOSE = 1e-5F;
    /** A camera far out, as a Sable plot lies, where a float alone could not place a light to the block. */
    private static final Vec3 CAMERA = new Vec3(2.0E7 + 0.5, 64.0, -3.25);
    /** A view turned a quarter about the vertical, so that positions and facings are seen to turn with it. */
    private static final Matrix4f VIEW = new Matrix4f().rotationY((float) Math.toRadians(90));
    /** The bytes of a light's shadows' entry after its first int. */
    private static final int ENTRY_REST = VisibilityVolumes.ENTRY_BYTES - Integer.BYTES;
    /** The game's light the lights hang in unless a test says otherwise: open sky, no block light. */
    private static final int OPEN_SKY = GameLight.LEVELS - 1;
    /** The most a light counts as, in the 255ths its count is written in. */
    private static final int MOST_COUNT_STEPS = Math.round(dev.luminel.api.Light.MAX_COUNT * DrawnLight.PART_STEPS);
    /**
     * Where the frame's block holds the lights' masks, the set of the lights with one, each light's blocks aboard a
     * ship, count, stand-in box and part, in bytes.
     */
    private static final int MASKS_AT = LightBlocks.FRAME_BYTES - LightBlocks.MASKS_BYTES;
    private static final int MASKED_AT = MASKS_AT - LightBlocks.MASKED_BYTES;
    private static final int SOURCES_AT = MASKED_AT - LightBlocks.SOURCES_BYTES;
    private static final int COUNTS_AT = SOURCES_AT - LightBlocks.COUNTS_BYTES;
    private static final int BOXES_AT = COUNTS_AT - LightBlocks.BOXES_BYTES;
    private static final int PARTS_AT = BOXES_AT - LightBlocks.PARTS_BYTES;
    /** No light standing in aboard a ship. */
    private static final LightBlocks.Sources NO_SOURCES = LightBlocks.Sources.NONE;
    /**
     * A row of far lights along the world's z, the axis two boxes are judged apart by last: how far ahead and how far
     * apart, in blocks.
     */
    private static final double FAR_ROW_AHEAD = 60;
    private static final double FAR_ROW_STEP = 4;
    /** Writes or judgments timed after as many untimed, and the most the median write may take, in ms: loose. */
    private static final int TIMED_WRITES = 200;
    private static final int WARM_UP_WRITES = 200;
    private static final double MOST_WRITE_MILLIS = 2;

    /** Shadows' entries that write nothing and keep no mask. */
    private static final LightBlocks.ShadowEntries NO_MASK = (into, light) -> { };
    /** The plane bound's snap of a GPU snapping corners to a 256th of a pixel. */
    private static final float SNAP = GpuFacts.read(8, "24 bits").planeSnap();

    private final LightBlocks blocks = new LightBlocks();

    @Test
    void theBlocksAreTheSizesTheShaderDeclares() {
        assertEquals(192 + 16 + 32 * 32 + 32 + 16 + 256 + 2048 + 512 + 4096 + 32 + 4096, LightBlocks.FRAME_BYTES,
            "with the bins, the lights standing in, the plane bound's row, a byte for each light's part, two ints"
                + " for each light's stand-in box, 16 bits for each light's count, four ints for its blocks aboard, a"
                + " bit for each light with a mask and four ints for its mask");
        assertEquals(12_320, LightBlocks.FRAME_BYTES, "within the 16 KB every target allows a block");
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
            NO_MASK, SNAP, new OwnBlocks());
        assertEquals(MASKS_AT, block.position());
        assertEquals(1920F, block.getFloat(0));
        assertEquals(1080F, block.getFloat(4));
        assertEquals(7, block.getInt(8));
        assertEquals(1, block.getInt(12));
        assertEquals(0F, block.getFloat(16));
        assertEquals(1, block.getInt(20), "a light of the frame has shadows");
        assertEquals(scene, block.getInt(24), "the game's fog lies over the scene, and marked particles");
        blocks.writeFrame(block.clear(), 1920, 1080, 7, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F,
            new TiledLights(), NO_MASK, SNAP, new OwnBlocks());
        assertEquals(0, block.getInt(12));
        assertEquals(1F, block.getFloat(16));
        assertEquals(0, block.getInt(20), "none has");
        assertEquals(0, block.getInt(24), "a shader pack fogs it its own way, and no particle is marked");
        assertEquals(SNAP, block.getFloat(PARTS_AT - 16), "the plane bound's row, before the lights' parts");
    }

    @Test
    void theFrameBlockTakesViewSpaceBackToTheWorldFromTheCamerasBlock() {
        ByteBuffer block = buffer(LightBlocks.FRAME_BYTES);
        blocks.writeFrame(block, 1920, 1080, 7, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F,
            new TiledLights(), NO_MASK, SNAP, new OwnBlocks());
        Matrix4f viewToWorld = matrixAt(block, 32);
        Vector3f seen = VIEW.transformPosition(new Vector3f(2, 1, -4));
        assertVec(new Vector3f(2, 1, -4), viewToWorld.transformPosition(seen), "back to the world from the camera");
        assertVec(new Vector3f(0.5F, 0F, 0.75F), block, 96);
    }

    @Test
    void theFrameBlockPlacesTheCameraInTheGameLightGridAndShadesFaces() {
        ByteBuffer block = buffer(LightBlocks.FRAME_BYTES);
        blocks.writeFrame(block, 1920, 1080, 7, false, 1F, false, 0, VIEW, CAMERA, 0.9F, 0.8F,
            new TiledLights(), NO_MASK, SNAP, new OwnBlocks());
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
            written, AS_SET, light -> OPEN_SKY, light -> -1, NO_SOURCES, new TiledLights(), new ScreenBounds());
        assertEquals(2, count);
        assertEquals(2 * VisibilityVolumes.ENTRY_BYTES, shadows.position(), "none for the light behind the camera");
        assertEquals(1, shadows.getInt(0), "the light round the camera first, as in the lights' block");
        assertEquals(0, shadows.getInt(VisibilityVolumes.ENTRY_BYTES));
        assertEquals(LightBlocks.OPEN_CONE_COSINE, lights.getFloat(28), "a point's inner cone open all round");
        assertEquals(LightBlocks.OPEN_CONE_COSINE, lights.getFloat(60), "and its outer cone");
    }

    @Test
    void eachLightWrittenIsHandedWithItsEndsAsDrawnAndNoOther() {
        Light ahead = point(20, 0, 0);
        Light above = point(0, 1, 0);
        Light behind = point(-20, 0, 0);
        List<Light> written = List.of(ahead, above, behind);
        double[] drawnAt = {CAMERA.x + 21, CAMERA.y, CAMERA.z, CAMERA.x + 21, CAMERA.y, CAMERA.z};
        LightBlocks.Ends held = (light, ends) -> System.arraycopy(light == ahead ? drawnAt
            : new double[] {light.x1(), light.y1(), light.z1(), light.x2(), light.y2(), light.z2()}, 0, ends, 0, 6);
        blocks.writeLights(buffer(LightBlocks.LIGHTS_BYTES), buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, written,
            held, light -> OPEN_SKY, light -> 0, NO_SOURCES, new TiledLights(), new ScreenBounds());
        List<DrawnLight> handed = new ArrayList<>();
        List<double[]> ends = new ArrayList<>();
        blocks.forEachWritten(written, (light, at) -> ends.add(at.clone()));
        blocks.forEachWritten(written, (light, at) -> handed.add(light));
        assertEquals(List.of(ahead, above), handed, "not the light behind the camera, which is not written");
        assertArrayEquals(drawnAt, ends.get(0), "where it is drawn");
        assertArrayEquals(new double[] {above.x1(), above.y1(), above.z1(), above.x2(), above.y2(), above.z2()},
            ends.get(1));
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
        blocks.writeLights(buffer(LightBlocks.LIGHTS_BYTES), shadows, swapping, VIEW, CAMERA, written, AS_SET,
            light -> OPEN_SKY, light -> 0, NO_SOURCES, new TiledLights(), new ScreenBounds());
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
    void lightsShowOnEverySurfaceAlikeButAboardAShipOrHangingApartWhereTheGridsLightFades() {
        Ship ship = new Ship(UUID.randomUUID(), 0, 0, 0, 1, 1, 1, new Matrix4d());
        ToIntFunction<DrawnLight> byDistance = light -> light.x1() > CAMERA.x + 20 ? 37 : 200;
        ToIntFunction<DrawnLight> bySide = light -> light.z1() > CAMERA.z ? 37 : 200;
        assertTrue(surfacesAlike(List.of(point(1, 0, 0), point(2, 0, 0)), light -> light.x1() > CAMERA.x + 1.5
            ? 37 : 200), "near the camera every light takes the grid's light, whatever it hangs in");
        assertFalse(surfacesAlike(List.of(point(1, 0, 0), point(2, 0, 0).aboard(ship)), light -> 37),
            "a light aboard a ship takes its own");
        assertTrue(surfacesAlike(List.of(point(35, 0, 0), point(36, 0, 0)), light -> 37),
            "past where the grid's light fades, lights hanging in the same light");
        assertFalse(surfacesAlike(List.of(point(35, 0, -6), point(35, 0, 6), point(36, 0, 0)), bySide),
            "there, lights hanging apart whose reach meets");
        assertTrue(surfacesAlike(List.of(point(35, 0, -12), point(35, 0, 12)), bySide),
            "there, lights hanging apart whose reach, a block more each, stops short of the other's");
        assertFalse(surfacesAlike(List.of(point(35, 0, -8.5), point(35, 0, 8.5)), bySide),
            "or meets within those blocks");
        Light along = new Light(CAMERA.x + 30, CAMERA.y, CAMERA.z - 12, CAMERA.x + 40, CAMERA.y, CAMERA.z - 12,
            0xFFFFFF, 1F, 8F, new Vector3f(), 1F);
        assertTrue(surfacesAlike(List.of(along, point(35, 0, 12)), bySide), "a segment's reach short of a point's");
        assertFalse(surfacesAlike(List.of(along, point(35, 0, 4)), bySide), "and meeting it");
        assertTrue(surfacesAlike(List.of(point(35, 0, -6), point(25, 0, 1)), bySide),
            "a light hanging apart whose reach meets a far one's but stops short of " + GameLightGrid.FADES_FROM);
        assertTrue(surfacesAlike(List.of(point(35, 0, 0), point(2, 0, 0)), byDistance),
            "a light hanging apart that reaches no farther than " + GameLightGrid.FADES_FROM);
    }

    @Test
    void lightsShowAlikeNearTheCameraButAboardAShip() {
        Ship ship = new Ship(UUID.randomUUID(), 0, 0, 0, 1, 1, 1, new Matrix4d());
        ToIntFunction<DrawnLight> bySide = light -> light.z1() > CAMERA.z ? 37 : 200;
        LightBlocks apart = written(List.of(point(35, 0, -6), point(35, 0, 6), point(36, 0, 0)), bySide);
        assertTrue(!apart.surfacesAlike() && apart.surfacesAlikeNear(),
            "far lights hanging apart whose reach meets show alike near the camera all the same");
        assertFalse(written(List.of(point(1, 0, 0), point(2, 0, 0).aboard(ship)), light -> 37).surfacesAlikeNear(),
            "a light aboard a ship takes its own light near the camera too");
    }

    @Test
    void theSurfaceIsWorkedOutOnceWithinAMarginOfWhereTheGridsLightFades() throws IOException {
        assertEquals(GameLightGrid.FADES_FROM - LightBlocks.SURFACE_MARGIN, LightBlocks.ONCE_WITHIN);
        try (InputStream in = getClass().getResourceAsStream("/assets/luminel/shaders/include/game_light_grid.glsl")) {
            assertNotNull(in, "game_light_grid.glsl is in the jar");
            assertTrue(new String(in.readAllBytes(), StandardCharsets.UTF_8).contains(
                "const float LUMINEL_SURFACE_ONCE_WITHIN = " + LightBlocks.ONCE_WITHIN + ";"));
        }
    }

    @Test
    @DisabledIfEnvironmentVariable(named = "CI", matches = "true",
        disabledReason = "a shared CI runner misses the time bound at random; the local gate keeps it")
    void farLightsEachInLightOfItsOwnAreJudgedApartCheaply() {
        List<Light> lights = new ArrayList<>();
        for (int at = 0; at < LightBlocks.MAX_LIGHTS; at++) {
            Light point = point(FAR_ROW_AHEAD, 0, FAR_ROW_STEP * (at - LightBlocks.MAX_LIGHTS / 2));
            lights.add(new Light(point.x1(), point.y1(), point.z1(), point.x1(), point.y1(), point.z1(), 0xFFFFFF, 1F,
                0.5F, new Vector3f(), 1F));
        }
        Map<DrawnLight, Integer> texels = new IdentityHashMap<>();
        lights.forEach(light -> texels.put(light, texels.size()));
        ToIntFunction<DrawnLight> own = texels::get;
        assertTrue(surfacesAlike(lights, own), "every one apart, each in its own light");
        double judged = medianJudgingMicros(lights, own);
        double apart = medianWriteMillis(lights, own);
        double alike = medianWriteMillis(lights, light -> 37);
        System.out.printf(Locale.ROOT, "%d far lights, each in its own light and apart: judged apart in a median"
            + " %.1f us, written in %.3f ms; all in one light: written in %.3f ms%n", lights.size(), judged, apart,
            alike);
        assertTrue(apart < MOST_WRITE_MILLIS, "written in " + apart + " ms");
    }

    /** The median time judging whether those lights, written hanging in that light, keep apart took, in µs. */
    private static double medianJudgingMicros(List<Light> lights, ToIntFunction<DrawnLight> gameLight) {
        LightBlocks writer = written(lights, gameLight);
        long[] nanos = new long[TIMED_WRITES];
        boolean apart = true;
        for (int judged = -WARM_UP_WRITES; judged < TIMED_WRITES; judged++) {
            long start = System.nanoTime();
            apart &= writer.farLightsKeepApart();
            if (judged >= 0) {
                nanos[judged] = System.nanoTime() - start;
            }
        }
        assertTrue(apart, "judged apart every time");
        Arrays.sort(nanos);
        return nanos[TIMED_WRITES / 2] / 1e3;
    }

    /** The median time writing those lights took, hanging in that light, over a number of writes after a warm-up. */
    private static double medianWriteMillis(List<Light> lights, ToIntFunction<DrawnLight> gameLight) {
        LightBlocks writer = new LightBlocks();
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        ByteBuffer shadows = buffer(VisibilityVolumes.BLOCK_BYTES);
        TiledLights tiled = new TiledLights();
        long[] nanos = new long[TIMED_WRITES];
        for (int write = -WARM_UP_WRITES; write < TIMED_WRITES; write++) {
            long start = System.nanoTime();
            writer.writeLights(block.clear(), shadows.clear(),
                (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, lights,
                AS_SET, gameLight, light -> -1, NO_SOURCES, tiled, new ScreenBounds());
            if (write >= 0) {
                nanos[write] = System.nanoTime() - start;
            }
        }
        Arrays.sort(nanos);
        return nanos[TIMED_WRITES / 2] / 1e6;
    }

    @Test
    void lightsOfEveryKindReachWhereTheGridsLightFadesByTheReachWrittenForTheShader() {
        Vector3f up = new Vector3f(0, 1, 0);
        Vector3f back = new Vector3f(-1, 0, 0);
        float inner = (float) Math.toRadians(20);
        float outer = (float) Math.toRadians(40);
        float reach = 4.3F;
        for (double far = 30; far <= 40; far += 0.25) {
            double x = CAMERA.x + far;
            Light segment = new Light(x - 3, CAMERA.y, CAMERA.z - 1, x, CAMERA.y + 0.5, CAMERA.z + 1, 0xFFFFFF, 1F,
                reach, new Vector3f(), 1F);
            List<Light> kinds = List.of(new Light(x, CAMERA.y, CAMERA.z, x, CAMERA.y, CAMERA.z, 0xFFFFFF, 1F, reach,
                new Vector3f(), 1F), segment, segment.runningTo(0x3050FF), new Light(x - 3, CAMERA.y, CAMERA.z - 1, x,
                CAMERA.y + 0.5, CAMERA.z + 1, 0xFFFFFF, 1F, reach, up, 1F), new Light(x, CAMERA.y, CAMERA.z, x,
                CAMERA.y, CAMERA.z, 0xFFFFFF, 1F, reach, back, 1F, false, inner, outer));
            for (Light light : kinds) {
                assertSurfacesByTheReachWritten(light, -1);
                assertSurfacesByTheReachWritten(light, 0.5);
            }
        }
    }

    /**
     * Writes a light, {@code takenOver} as far as it stands in, beside one hanging apart past where the grid's light
     * fades whose reach meets it, and holds {@link LightBlocks#surfacesAlike} to the lights' block as the shader reads
     * it: alike unless both may light a place that far by the reach written in their first w.
     */
    private static void assertSurfacesByTheReachWritten(Light light, double takenOver) {
        Light apart = new Light(CAMERA.x + 38, CAMERA.y, CAMERA.z, CAMERA.x + 48, CAMERA.y, CAMERA.z, 0xFFFFFF, 1F, 8F,
            new Vector3f(), 1F);
        LightBlocks writer = new LightBlocks();
        ByteBuffer lights = buffer(LightBlocks.LIGHTS_BYTES);
        int count = writer.writeLights(lights, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, each) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA,
            List.of(apart, light), AS_SET, each -> each == apart ? 200 : 37, each -> each == apart ? -1 : takenOver,
            NO_SOURCES, new TiledLights(), new ScreenBounds());
        assertEquals(2, count, "both written");
        Set<Integer> farTexels = new HashSet<>();
        for (int at = 0; at < count; at++) {
            int start = at * LightBlocks.LIGHT_BYTES;
            float ends = Math.max(vectorAt(lights, start).length(), vectorAt(lights, start + 16).length());
            if (ends + lights.getFloat(start + LightBlocks.REACH_AT) + LightBlocks.SURFACE_MARGIN
                > GameLightGrid.FADES_FROM) {
                farTexels.add((int) lights.getFloat(start + 44) % LightBlocks.ABOARD_SHIP);
            }
        }
        assertEquals(farTexels.size() <= 1, writer.surfacesAlike(), light + " standing in " + takenOver);
    }

    @Test
    void theGridsLightFadesWhereTheShaderSays() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/assets/luminel/shaders/include/game_light_grid.glsl")) {
            assertNotNull(in, "game_light_grid.glsl is in the jar");
            assertTrue(new String(in.readAllBytes(), StandardCharsets.UTF_8).contains(
                "const float LUMINEL_GAME_LIGHT_FADE_FROM = " + GameLightGrid.FADES_FROM + ";"));
        }
    }

    /** Whether the lights written from the test's view, hanging in that light, show on every surface alike. */
    private static boolean surfacesAlike(List<Light> lights, ToIntFunction<DrawnLight> gameLight) {
        return written(lights, gameLight).surfacesAlike();
    }

    /** A fresh writer that has written those lights, hanging in that light, none standing in. */
    private static LightBlocks written(List<Light> lights, ToIntFunction<DrawnLight> gameLight) {
        LightBlocks writer = new LightBlocks();
        writer.writeLights(buffer(LightBlocks.LIGHTS_BYTES), buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, lights,
            AS_SET, gameLight, light -> -1, NO_SOURCES, new TiledLights(), new ScreenBounds());
        return writer;
    }

    @Test
    void aLightStandingInIsMarkedWithHowFarItStandsIn() {
        List<Light> lights = List.of(point(1, 0, 0), point(0, 1, 0), point(0, 0, 1), point(1, 1, 0));
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        blocks.writeLights(block, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, lights,
            AS_SET, light -> 37, light -> (lights.indexOf(light) - 1) * 0.5, NO_SOURCES, new TiledLights(),
            new ScreenBounds());
        int faded = (LightBlocks.STAND_IN_STEPS + 1) * LightBlocks.STAND_IN_FADE_STEPS;
        assertEquals(37F, block.getFloat(44), "not placed standing in");
        assertEquals(37F + 512F * (1 + faded), block.getFloat(LightBlocks.LIGHT_BYTES + 44),
            "placed so, nothing taken over yet, faded in");
        assertEquals(37F + 512F * (1 + 32 + faded), block.getFloat(2 * LightBlocks.LIGHT_BYTES + 44),
            "half way, 32 steps more");
        assertEquals(37F + 512F * (1 + 63 + faded), block.getFloat(3 * LightBlocks.LIGHT_BYTES + 44),
            "wholly, all 63");
    }

    @Test
    void theStandInMarksAreTheShadersSteps() throws IOException {
        String lighting = lightingGlsl();
        assertTrue(lighting.contains("const int LUMINEL_STANDS_IN = 2 * LUMINEL_ABOARD_SHIP;"));
        assertTrue(lighting.contains("const int LUMINEL_STAND_IN_STEPS = " + LightBlocks.STAND_IN_STEPS + ";"));
        assertTrue(lighting.contains("const int LUMINEL_STAND_IN_FADE_STEPS = "
            + LightBlocks.STAND_IN_FADE_STEPS + ";"));
        assertTrue(lighting.contains("const float LUMINEL_BRIGHTNESS = " + LightBlocks.BRIGHTNESS + ";"),
            "the shader takes a standing-in light's strength out of its color by the brightness it was drawn at");
    }

    @Test
    void theRunningColorsBitsAreTheShaders() throws IOException {
        String lighting = lightingGlsl();
        assertTrue(lighting.contains(String.format("const int LUMINEL_COLORS_RUN = 0x%08X;",
            LightBlocks.COLORS_RUN)));
        assertTrue(lighting.contains(String.format("const int LUMINEL_SECOND_BRIGHTER = 0x%08X;",
            LightBlocks.SECOND_BRIGHTER)));
        assertTrue(lighting.contains("const float LUMINEL_COLORS_RUN_FROM = 1.5;"),
            "between the most a cosine reaches, 1, and the least a running color's w reads, 2");
    }

    @Test
    void aRunningColorsBitsArePinned() {
        assertEquals(0x400000FF, LightBlocks.runningColors(0xFF0000, 0x0000FF),
            "as bright at both ends: the first's color written, the second's blue whole");
        assertEquals(0x41200000, LightBlocks.runningColors(0x200000, 0x40C0FF),
            "the second the brighter, so marked, the first's dark red against its brightest channel");
        assertEquals(0x40804020, LightBlocks.runningColors(0x804020, 0x402010),
            "the second against the first's brightest, 128: each of its channels doubled, rounded");
        assertEquals(0x41000000, LightBlocks.runningColors(0x000000, 0xFFFFFF),
            "black to white: the second marked brighter, the first's bytes none");
    }

    @Test
    void aRunningColorsWIsAlwaysANormalFloatPastEveryCosine() {
        int[] colors = {0x000000, 0x000001, 0x010000, 0x7F7F7F, 0x800000, 0xFF00FF, 0xFFFFFF, 0x123456};
        for (int start : colors) {
            for (int end : colors) {
                float w = Float.intBitsToFloat(LightBlocks.runningColors(start, end));
                assertTrue(w >= 2F && w < 32F, String.format("%06x to %06x reads %s", start, end, w));
                assertTrue(Math.abs(w) >= Float.MIN_NORMAL, "never a denormal, which a GPU may flush to 0");
            }
        }
    }

    @Test
    void aSegmentWhoseColorRunsCarriesItsBrighterEndAndTheOtherInItsSecondW() {
        Light running = new Light(CAMERA.x + 1, CAMERA.y, CAMERA.z, CAMERA.x + 1, CAMERA.y, CAMERA.z - 4, 0x200000,
            0.5F, 8F, new Vector3f(), 1F).runningTo(0x40C0FF);
        ByteBuffer block = lightsRoundTheCamera(List.of(running, point(0, 1, 0)));
        assertEquals(0x41200000, block.getInt(28), "the second w marks the color running, the second end brighter");
        float strength = 0.5F * LightBlocks.BRIGHTNESS;
        assertVec(new Vector3f(0x40 / 255F * strength, 0xC0 / 255F * strength, strength), block, 32);
        assertEquals(LightBlocks.OPEN_CONE_COSINE, block.getFloat(LightBlocks.LIGHT_BYTES + 28),
            "a light of one color keeps its open cone");
    }

    @Test
    void theShaderReadsARunningColorBackAtEachEndAndBetween() {
        int[][] runs = {{0xFF0000, 0x0000FF}, {0x200000, 0x40C0FF}, {0xFFFFFF, 0x101010}, {0x000000, 0xFF8000},
            {0x804020, 0x402010}};
        for (int[] run : runs) {
            Light running = new Light(CAMERA.x + 1, CAMERA.y, CAMERA.z, CAMERA.x + 1, CAMERA.y, CAMERA.z - 4, run[0],
                0.75F, 8F, new Vector3f(), 0.5F).runningTo(run[1]);
            ByteBuffer block = lightsRoundTheCamera(List.of(running));
            float strength = 0.75F * 0.5F * LightBlocks.BRIGHTNESS;
            String which = String.format("%06x to %06x", run[0], run[1]);
            for (float along : new float[] {0F, 0.25F, 0.5F, 1F}) {
                Vector3f expected = new Vector3f(mixed(run, 16, along), mixed(run, 8, along), mixed(run, 0, along))
                    .mul(strength);
                Vector3f read = colorAlong(block.getFloat(28), vectorAt(block, 32), along);
                assertEquals(expected.x, read.x, strength / 255F, which + " red at " + along);
                assertEquals(expected.y, read.y, strength / 255F, which + " green at " + along);
                assertEquals(expected.z, read.z, strength / 255F, which + " blue at " + along);
            }
        }
    }

    @Test
    void aLightKeptWholeIsMarkedTakenOverAndFadedInWholeWhateverItsFade() {
        Light fading = new Light(CAMERA.x + 1, CAMERA.y, CAMERA.z, CAMERA.x + 1, CAMERA.y, CAMERA.z, 0xFFFFFF, 1F, 8F,
            new Vector3f(), 0.5F);
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        blocks.writeLights(block, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA,
            List.of(fading, fading), AS_SET, light -> 37, light -> LightBlocks.KEPT_WHOLE, NO_SOURCES,
            new TiledLights(), new ScreenBounds());
        int whole = (LightBlocks.STAND_IN_STEPS + 1) * LightBlocks.STAND_IN_FADE_STEPS;
        assertEquals(37F + 512F * (1 + LightBlocks.STAND_IN_STEPS + whole), block.getFloat(44), "its blocks going out"
            + " while the terrain still shows their light, at a fade of 0.5");
    }

    @Test
    void aStandingInLightsStrengthAtAPlaceIsItsColorThereTimesItsIntensity() {
        Light chase = new Light(CAMERA.x + 1, CAMERA.y, CAMERA.z, CAMERA.x + 1, CAMERA.y, CAMERA.z - 4, 0xFFFFFF,
            0.8F, 8F, new Vector3f(), 0.5F).runningTo(0x202020);
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        blocks.writeLights(block, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA,
            List.of(chase), AS_SET, light -> 0, light -> 1.0, NO_SOURCES, new TiledLights(), new ScreenBounds());
        float fade = (int) block.getFloat(44) / 512 - 1 - LightBlocks.STAND_IN_STEPS;
        fade = fade / (LightBlocks.STAND_IN_STEPS + 1) / LightBlocks.STAND_IN_FADE_STEPS;
        for (float along : new float[] {0F, 0.5F, 1F}) {
            Vector3f there = colorAlong(block.getFloat(28), vectorAt(block, 32), along);
            float strength = Math.max(there.x, Math.max(there.y, there.z)) / (fade * LightBlocks.BRIGHTNESS);
            float brightest = (255F + (0x20 - 255F) * along) / 255F;
            assertEquals(brightest * 0.8F, strength, 1F / 255F, "the strength at " + along + " of the way along");
        }
    }

    /** The shader's lighting math as the jar holds it. */
    private String lightingGlsl() throws IOException {
        return shaderInclude("lighting.glsl");
    }

    /** One of the shader's includes as the jar holds it. */
    private String shaderInclude(String name) throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/assets/luminel/shaders/include/" + name)) {
            assertNotNull(in, name + " is in the jar");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void theFramesBitsForTheShadowEntriesAreTheShaders() throws IOException {
        String blocks;
        try (InputStream in = getClass().getResourceAsStream("/assets/luminel/shaders/include/light_blocks.glsl")) {
            blocks = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertTrue(blocks.contains("#define LUMINEL_VOLUMES_COLORED " + LightBlocks.VOLUMES_COLORED + "\n")
            && blocks.contains("#define LUMINEL_SHIP_ENTRIES " + LightBlocks.SHIP_ENTRIES + "\n"),
            "the bits saying a colored volume or a ship entry is written are the shader's");
        assertTrue(blocks.contains("#define LUMINEL_SURFACES_SPLIT " + LightBlocks.SURFACES_SPLIT + "\n"),
            "the bit splitting a frame by distance is the shader's");
        assertTrue(blocks.contains("#define LUMINEL_SCENE_FULL_BRIGHT " + LightBlocks.SCENE_FULL_BRIGHT + "\n"),
            "and the bit leaving pixels marked full-bright as drawn");
        assertTrue(blocks.contains("#define LUMINEL_OWN_SHADED " + LightBlocks.OWN_SHADED + "\n"),
            "and the play tests' bit shading a light's own block with the lights standing in");
    }

    @Test
    void theFalloffIsTheShaders() throws IOException {
        String lighting = lightingGlsl();
        assertTrue(lighting.contains("const float LUMINEL_DISTANCE_FALLOFF = " + LightBlocks.DISTANCE_FALLOFF + ";"),
            "the falloff Veil's lights are matched to is the shader's");
    }

    @Test
    void aReachStaysItselfWithAFalloffInItsLowBits() {
        for (float reach : new float[] {6F, 7.5F, 32F, 54F, 96F}) {
            assertEquals(Float.floatToRawIntBits(reach), Float.floatToRawIntBits(LightBlocks.packedReach(reach, 1F)),
                reach + " to the bit at a falloff of 1");
        }
        for (float reach : new float[] {0.1F, 4.3F, 32F, 95.9F}) {
            for (float falloff : new float[] {1F, 0.5F, 0F}) {
                assertEquals(reach, LightBlocks.packedReach(reach, falloff), reach / (1 << 15), "at " + falloff);
            }
        }
    }

    @Test
    void theShaderReadsTheFalloffBackFromTheReach() throws IOException {
        String lighting = lightingGlsl();
        assertTrue(lighting.contains("    float tightness = LUMINEL_DISTANCE_FALLOFF\n"
            + "        - float(floatBitsToInt(reach) & 255) * (LUMINEL_DISTANCE_FALLOFF / 255.0);\n"), "as read here");
        assertTrue(lighting.contains("(reachSquared + tightness * distanceSquared)"), "and dimmed by here");
        float[] falloffs = {1F, 0.75F, 0.5F, 0.25F, 0F};
        double[] left = {0.1125, 0.168, 0.252, 0.376, 0.5625};
        for (int at = 0; at < falloffs.length; at++) {
            int gentler = Float.floatToRawIntBits(LightBlocks.packedReach(8F, falloffs[at])) & 255;
            float tightness = LightBlocks.DISTANCE_FALLOFF - gentler * (LightBlocks.DISTANCE_FALLOFF / 255F);
            assertEquals(left[at], 0.75 * 0.75 / (1 + tightness / 4), 0.002, "halfway to the reach at " + falloffs[at]);
        }
    }

    @Test
    void aShaderPackIsHandedTheSameReachAndFalloffAsOurShader() {
        List<TestSpot> lamp = List.of(new TestSpot(CAMERA.x, CAMERA.y + 1, CAMERA.z, 0, -1, 0, 4.3F, 0.3F, 0.5F, 0F,
            0F, 0.5F));
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        blocks.writeLights(block, buffer(VisibilityVolumes.BLOCK_BYTES), NO_MASK, VIEW, CAMERA, lamp, AS_SET,
            light -> OPEN_SKY, light -> -1, NO_SOURCES, new TiledLights(), new ScreenBounds());
        ByteBuffer texture = buffer(ShaderPackLights.BYTES);
        new ShaderPackLights().write(texture, VIEW, CAMERA, lamp, 0);
        int written = Float.floatToRawIntBits(LightBlocks.packedReach(4.3F, 0.5F));
        assertEquals(written, block.getInt(LightBlocks.REACH_AT), "our shader's");
        assertEquals(written, texture.order(ByteOrder.LITTLE_ENDIAN)
            .getInt(Integer.BYTES * (ShaderPackLights.LIGHTS_AT + ShaderPackLights.LIGHT_REACH)), "a pack's");
    }

    @Test
    void aLightStandingInIsMarkedWithItsFade() {
        Ship ship = new Ship(UUID.randomUUID(), 0, 0, 0, 1, 1, 1, new Matrix4d());
        List<Light> lights = List.of(
            new Light(CAMERA.x + 1, CAMERA.y, CAMERA.z, CAMERA.x + 1, CAMERA.y, CAMERA.z, 0xFF8000, 0.5F, 8F,
                new Vector3f(), 0.25F),
            new Light(CAMERA.x, CAMERA.y + 1, CAMERA.z, CAMERA.x, CAMERA.y + 1, CAMERA.z, 0x804000, 0.5F, 8F,
                new Vector3f(), 1F).aboard(ship));
        ByteBuffer block = buffer(LightBlocks.LIGHTS_BYTES);
        blocks.writeLights(block, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, lights,
            AS_SET, light -> 255, light -> 1.0, NO_SOURCES, new TiledLights(), new ScreenBounds());
        int steps = LightBlocks.STAND_IN_STEPS + 1;
        assertEquals(255F + 512F * (1 + 63 + steps * 64), block.getFloat(44), "a quarter faded in, 64 of 255 steps");
        assertEquals(255F + 256F + 512F * (1 + 63 + steps * LightBlocks.STAND_IN_FADE_STEPS),
            block.getFloat(LightBlocks.LIGHT_BYTES + 44), "wholly, aboard a ship: the most, still exact");
    }

    @Test
    void theShaderReadsALightsWUnrounded() throws IOException {
        assertTrue(lightingGlsl().contains("int luminelWritten(vec4 color) {\n    return int(color.w);\n}\n"),
            "from 2^23 on, which the marks pass, adding a half would make odd numbers the next");
        for (String include : List.of("lighting.glsl", "depth_lights.glsl", "stand_in.glsl", "particle_light.glsl")) {
            assertFalse(shaderInclude(include).contains("color.w + "), include + " reads it through luminelWritten");
        }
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
    void theColorCarriesTheIntensityFadeAndBrightness() {
        Light dimmed = new Light(CAMERA.x, CAMERA.y, CAMERA.z, CAMERA.x, CAMERA.y, CAMERA.z, 0xFF8000, 0.5F, 8F,
            new Vector3f(), 0.5F);
        ByteBuffer block = lightsRoundTheCamera(List.of(dimmed));
        float strength = 0.25F * LightBlocks.BRIGHTNESS;
        assertVec(new Vector3f(strength, 0x80 / 255F * strength, 0F), block, 32);
    }

    @Test
    void eachLightCarriesTheGameLightWhereItHangsBesideItsColor() {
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
            (float) Math.toRadians(25), 0);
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
    void theLightsTheTilesListAreWrittenNearestFirst() {
        ByteBuffer lights = buffer(LightBlocks.LIGHTS_BYTES);
        assertEquals(3, write(lights, new TiledLights(), List.of(point(40, 0, 0), point(20, 0, 0), point(30, 1, 0)),
            light -> OPEN_SKY));
        assertVec(VIEW.transformPosition(new Vector3f(20, 0, 0)), lights, 0);
        assertVec(VIEW.transformPosition(new Vector3f(30, 1, 0)), lights, LightBlocks.LIGHT_BYTES);
        assertVec(VIEW.transformPosition(new Vector3f(40, 0, 0)), lights, 2 * LightBlocks.LIGHT_BYTES);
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
        blocks.writeFrame(frame, 1920, 1080, 3, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F, tiled, NO_MASK,
            SNAP, new OwnBlocks());
        assertEquals(MASKS_AT, frame.position());
        assertEquals(2, frame.getInt(168), "how many lights reach round the camera");
    }

    @Test
    void theFrameBlockEndsWithEachLightsPartAByteEachInTheOrderTheLightsAreWritten() {
        Light ahead = point(20, 0, 0).parted(64 / 255F);
        Light above = point(0, 1, 0);
        Light before = point(1, 0, 0).parted(0.5F);
        ByteBuffer lights = buffer(LightBlocks.LIGHTS_BYTES);
        TiledLights tiled = new TiledLights();
        assertEquals(3, writeWith(blocks, lights, tiled, List.of(ahead, above, before)));
        ByteBuffer frame = buffer(LightBlocks.FRAME_BYTES);
        blocks.writeFrame(frame, 1920, 1080, 3, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F, tiled, NO_MASK,
            SNAP, new OwnBlocks());
        assertEquals(MASKS_AT, frame.position());
        assertEquals(255, partRead(frame, 0), "the light round the camera, written first, all of its blocks' light");
        assertEquals(128, partRead(frame, 1), "the light a block off, half, to a byte's step");
        assertEquals(64, partRead(frame, 2), "the light farthest off, written last");
    }

    @Test
    void theMostALightCountsAsFitsTheSixteenBitsItsCountIsWrittenIn() {
        assertTrue(MOST_COUNT_STEPS <= 0xFFFF, "Light.MAX_COUNT in 255ths: " + MOST_COUNT_STEPS);
    }

    @Test
    void theFrameBlockEndsWithEachLightsCountSixteenBitsEachToA255thUpToTheMost() {
        for (int from = DrawnLight.PART_STEPS; from <= MOST_COUNT_STEPS; from += LightBlocks.MAX_LIGHTS) {
            List<Light> counted = new ArrayList<>();
            for (int step = from; step < from + LightBlocks.MAX_LIGHTS; step++) {
                counted.add(point(0, 1, 0).counted(Math.min(step, MOST_COUNT_STEPS) / (float) DrawnLight.PART_STEPS));
            }
            TiledLights tiled = new TiledLights();
            assertEquals(LightBlocks.MAX_LIGHTS, writeWith(blocks, buffer(LightBlocks.LIGHTS_BYTES), tiled, counted));
            ByteBuffer frame = buffer(LightBlocks.FRAME_BYTES);
            blocks.writeFrame(frame, 1920, 1080, LightBlocks.MAX_LIGHTS, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F,
                tiled, NO_MASK, SNAP, new OwnBlocks());
            assertEquals(MASKS_AT, frame.position());
            for (int light = 0; light < LightBlocks.MAX_LIGHTS; light++) {
                assertEquals(Math.min(from + light, MOST_COUNT_STEPS), countRead(frame, light),
                    "light " + light + " from " + from);
            }
        }
    }

    @Test
    void aFrameIsMarkedCountedOnlyWhereALightWrittenCountsAsMoreThanOne() {
        ByteBuffer frame = buffer(LightBlocks.FRAME_BYTES);
        int scene = LightBlocks.SCENE_FOGGED;
        assertEquals(scene, sceneBits(frame, scene, point(0, 1, 0), point(1, 0, 0).parted(0.5F)),
            "every count 1, a share apart");
        assertEquals(scene | LightBlocks.COUNTED, sceneBits(frame, scene, point(0, 1, 0),
            point(1, 0, 0).counted(1F + 1F / DrawnLight.PART_STEPS)), "one counting as a 255th more");
        assertEquals(scene, sceneBits(frame, scene, point(0, 1, 0), point(1, 0, 0).counted(1F + 0.4F
            / DrawnLight.PART_STEPS)), "less than half a step, written as 1");
        assertEquals(scene, sceneBits(frame, scene, point(0, 1, 0), point(-20, 0, 0).counted(4F)),
            "one counting as four behind the camera, not written");
        assertEquals(0, sceneBits(frame, 0, point(0, 1, 0)), "the next frame's lights all count as 1 again");
    }

    @Test
    void thePlayTestsOwnShadedBitReachesTheFrameBesideCounted() {
        ByteBuffer frame = buffer(LightBlocks.FRAME_BYTES);
        assertEquals(LightBlocks.OWN_SHADED | LightBlocks.COUNTED, sceneBits(frame, LightBlocks.OWN_SHADED,
            point(0, 1, 0), point(1, 0, 0).counted(2F)), "the switch off, in the word ownSkipped reads, by COUNTED");
        assertEquals(0, sceneBits(frame, 0, point(0, 1, 0)), "the switch on, the next frame skips again");
    }

    @Test
    void theCountIsReadAsTheShaderReadsItAndOnlyInAFrameMarkedCounted() throws IOException {
        String blocksGlsl = shaderInclude("light_blocks.glsl");
        assertTrue(blocksGlsl.contains("#define LUMINEL_COUNTS_ROW "
            + COUNTS_AT / ROW_BYTES + "\n"));
        assertTrue(blocksGlsl.contains("#define LUMINEL_COUNTED " + LightBlocks.COUNTED + "\n"));
        assertTrue(blocksGlsl.contains(String.join("\n",
            "bool luminelCounted() {",
            "    return (Frame[1].z & LUMINEL_COUNTED) != 0;",
            "}")), "a frame is counted as COUNTED marks it");
        assertTrue(blocksGlsl.contains(String.join("\n",
            "float luminelCountsAs(int light, bool counted) {",
            "    if (!counted) {",
            "        return 1.0;",
            "    }",
            "    int word = light / 2;",
            "    int bits = Frame[LUMINEL_COUNTS_ROW + word / 4][word - word / 4 * 4];",
            "    return float((bits >> (light - word * 2) * 16) & 65535) / LUMINEL_PART_STEPS;",
            "}")), "the shader reads the count as countRead here does: change both");
        String depthLights = shaderInclude("depth_lights.glsl");
        for (String loop : new String[] {"addEachDelivered(lit, lights, first", "sumEachSky(lit, shown, lights, first",
            "sumEachStandIn(lit, sum, lights, first"}) {
            assertTrue(depthLights.contains("if (luminelCounted()) {\n        " + loop
                + ", true);\n    } else {\n        " + loop + ", false);\n    }"),
                "each path's first loop compiled for each answer: " + loop);
        }
    }

    /**
     * Writes the lights from the test's view and the frame's block after them, scene its bits as asked; the bits it
     * holds for the scene as written.
     */
    private int sceneBits(ByteBuffer frame, int scene, Light... written) {
        TiledLights tiled = new TiledLights();
        int count = writeWith(blocks, buffer(LightBlocks.LIGHTS_BYTES), tiled, List.of(written));
        blocks.writeFrame(frame.clear(), 1920, 1080, count, false, 1F, false, scene, VIEW, CAMERA, 0.5F, 1F, tiled,
            NO_MASK, SNAP, new OwnBlocks());
        return frame.getInt(24);
    }

    @Test
    void theFrameBlockEndsWithEachLightsStandInBoxWhereItStandsInNowAndItsBoxLiesInTheBits() {
        Light standing = point(1, 0, 0).boxed(-2, 0, 0, 3, 1, 0);
        Light notStanding = point(2, 0, 0).boxed(0, 0, 0, 2, 0, 0);
        Light farOut = point(3, 0, 0).boxed(LightBlocks.BOX_BIAS, 0, 0, LightBlocks.BOX_BIAS, 0, 0);
        List<Light> written = List.of(standing, notStanding, farOut, point(4, 0, 0));
        ByteBuffer lights = buffer(LightBlocks.LIGHTS_BYTES);
        TiledLights tiled = new TiledLights();
        assertEquals(4, blocks.writeLights(lights, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, written,
            AS_SET, light -> OPEN_SKY, light -> light == notStanding ? -1 : 0, NO_SOURCES, tiled,
            new ScreenBounds()));
        ByteBuffer frame = buffer(LightBlocks.FRAME_BYTES);
        blocks.writeFrame(frame, 1920, 1080, 4, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F, tiled, NO_MASK,
            SNAP, new OwnBlocks());
        assertEquals(MASKS_AT, frame.position());
        assertArrayEquals(new int[] {-2, 0, 0, 3, 1, 0}, boxRead(frame, 0), "from the camera's block, both corners");
        assertArrayEquals(null, boxRead(frame, 1), "a light not placed standing in");
        assertArrayEquals(null, boxRead(frame, 2), "a box past what ten bits an axis hold");
        assertArrayEquals(null, boxRead(frame, 3), "no box");
        assertEquals(4F, nearerBox(frame, 0, new float[] {6F, 0.5F, 0.5F}, 100F), CLOSE,
            "two blocks past the box's east face");
        assertEquals(0F, nearerBox(frame, 0, new float[] {0.5F, 0.5F, 0.5F}, 100F), "within it");
        assertEquals(1F, nearerBox(frame, 0, new float[] {6F, 0.5F, 0.5F}, 1F), "the light nearer");
        assertEquals(9F, nearerBox(frame, 3, new float[] {0.5F, 0.5F, 0.5F}, 9F), "the light alone, no box");
    }

    @Test
    void theStandInBoxIsReadAsTheShaderReadsIt() throws IOException {
        String blocksGlsl = shaderInclude("light_blocks.glsl");
        assertTrue(blocksGlsl.contains("#define LUMINEL_BOXES_ROW "
            + BOXES_AT / ROW_BYTES + "\n"));
        assertTrue(blocksGlsl.contains("#define LUMINEL_BOX_HELD " + LightBlocks.BOX_HELD + "\n"));
        assertTrue(blocksGlsl.contains("const int LUMINEL_BOX_BIAS = " + LightBlocks.BOX_BIAS + ";"));
        assertTrue(blocksGlsl.contains(String.join("\n",
            "float luminelNearerBox(int light, vec3 place, float distanceSquared) {",
            "    ivec2 box = luminelStandInBox(light);",
            "    if ((box.x & LUMINEL_BOX_HELD) == 0) {",
            "        return distanceSquared;",
            "    }",
            "    vec3 least = vec3(((ivec3(box.x) >> ivec3(0, 10, 20)) & 1023) - LUMINEL_BOX_BIAS);",
            "    vec3 most = vec3(((ivec3(box.y) >> ivec3(0, 10, 20)) & 1023) - LUMINEL_BOX_BIAS) + 1.0;",
            "    vec3 outside = max(max(least - place, place - most), 0.0);",
            "    return min(distanceSquared, dot(outside, outside));",
            "}")), "the shader reads the box as nearerBox here does: change both");
        assertTrue(blocksGlsl.contains(String.join("\n",
            "    ivec4 row = Frame[LUMINEL_BOXES_ROW + light / 2];",
            "    return light % 2 == 0 ? row.xy : row.zw;")), "two ints a light, two lights a row");
        String depthLights = shaderInclude("depth_lights.glsl");
        assertTrue(depthLights.contains("Lights[light * 4 + 3])\n            || reachesFromBox(light, position);"),
            "a pixel past a light's reach but in its box's is lit");
        assertTrue(depthLights.contains(String.join("\n",
            "    if (pastReach(light, lit, distanceSquared)) {",
            "        vec4 color = colorAt(light, lit.position);",
            "        if (luminelHasStandInBox(light) && luminelStandsIn(color)) {",
            "            reachStandIn(light, count, masked, lit, color, distanceSquared, vec3(-1.0), sum);")),
            "and recolored by that light there, though it delivers nothing");
        assertTrue(depthLights.contains("luminelNearerBox(light, lit.volumePlace.place, distanceSquared)")
            && shaderInclude("particle_light.glsl").contains("luminelNearerBox(light, at.place, distanceSquared)"),
            "surfaces and particles recolor as far from the box as from the light");
    }

    @Test
    void aLightStandingInIsDrawnWhereItsBoxIsInReachThoughItsOwnReachIsNot() {
        Light behind = point(-20, 0, 0);
        assertEquals(0, write(buffer(LightBlocks.LIGHTS_BYTES), new TiledLights(), List.of(behind),
            light -> OPEN_SKY), "behind the camera, out of reach of the screen");
        assertEquals(1, write(buffer(LightBlocks.LIGHTS_BYTES), new TiledLights(),
            List.of(behind.boxed(-20, 0, 0, -5, 0, 0)), light -> OPEN_SKY),
            "its box reaching to five blocks behind the camera, and its reach past it");
    }

    @Test
    void aBoxsCornerTakesTenBitsAnAxisFromTheCamerasBlock() {
        assertEquals(LightBlocks.BOX_BIAS | LightBlocks.BOX_BIAS << 10 | LightBlocks.BOX_BIAS << 20,
            LightBlocks.boxCorner(0, 0, 0));
        assertEquals(0, LightBlocks.boxCorner(-LightBlocks.BOX_BIAS, -LightBlocks.BOX_BIAS, -LightBlocks.BOX_BIAS));
        assertEquals(-1, LightBlocks.boxCorner(-LightBlocks.BOX_BIAS - 1, 0, 0));
        assertEquals(-1, LightBlocks.boxCorner(0, 0, LightBlocks.BOX_BIAS));
        assertEquals(1023 << 20, LightBlocks.boxCorner(-LightBlocks.BOX_BIAS, -LightBlocks.BOX_BIAS,
            LightBlocks.BOX_BIAS - 1));
    }

    @Test
    void aLightStandingInAboardAShipHasItsBlocksWrittenAsTheShaderReadsThemAndNoBox() throws IOException {
        Ship ship = new Ship(UUID.randomUUID(), 0, 0, 0, 1, 1, 1, new Matrix4d());
        Light aboard = point(1, 0, 0).boxed(0, 0, 0, 1, 0, 0).aboard(ship);
        Light farOut = point(2, 0, 0).aboard(ship);
        Light notStanding = point(3, 0, 0).aboard(ship);
        Light offShip = point(4, 0, 0);
        LightBlocks.Sources sources = (light, ends) -> {
            double out = light == farOut ? 100 : 0;
            double[] at = {CAMERA.x + 3.5 + out, CAMERA.y + 1.5, CAMERA.z - 2.5, CAMERA.x - 0.5, CAMERA.y + 1.5,
                CAMERA.z - 2.5};
            System.arraycopy(at, 0, ends, 0, at.length);
            return 12;
        };
        TiledLights tiled = new TiledLights();
        assertEquals(4, blocks.writeLights(buffer(LightBlocks.LIGHTS_BYTES), buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA,
            List.of(aboard, farOut, notStanding, offShip), AS_SET, light -> OPEN_SKY,
            light -> light == notStanding ? -1 : 1, sources, tiled, new ScreenBounds()));
        ByteBuffer frame = buffer(LightBlocks.FRAME_BYTES);
        blocks.writeFrame(frame, 1920, 1080, 4, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F, tiled, NO_MASK,
            SNAP, new OwnBlocks());
        assertEquals(LightBlocks.ABOARD_SOURCES, frame.getInt(24) & LightBlocks.ABOARD_SOURCES,
            "the frame marked as reading them");
        float[] read = sourceRead(frame, 0);
        assertEquals(12F, read[6], "its blocks' brightest level");
        assertArrayEquals(new float[] {3.5F + 0.5F, 1.5F, -2.5F + 0.75F, -0.5F + 0.5F, 1.5F, -2.5F + 0.75F},
            Arrays.copyOf(read, 6), CLOSE, "both ends from the camera's block");
        assertArrayEquals(null, boxRead(frame, 0), "a stand-in box counts for nothing aboard");
        assertEquals((float) Short.MAX_VALUE / LightBlocks.SOURCE_STEPS, sourceRead(frame, 1)[0], CLOSE,
            "an end past what 16 bits hold, held to the most");
        assertArrayEquals(new float[7], sourceRead(frame, 2), "none for a light aboard not standing in");
        assertArrayEquals(new float[7], sourceRead(frame, 3), "nor for one off a ship");
        String blocksGlsl = shaderInclude("light_blocks.glsl");
        assertTrue(blocksGlsl.contains("#define LUMINEL_SOURCES_ROW " + SOURCES_AT / ROW_BYTES + "\n"));
        assertTrue(blocksGlsl.contains("#define LUMINEL_ABOARD_SOURCES " + LightBlocks.ABOARD_SOURCES + "\n"));
        assertTrue(blocksGlsl.contains("const float LUMINEL_SOURCE_STEPS = " + LightBlocks.SOURCE_STEPS + ".0;"));
        assertTrue(blocksGlsl.contains(String.join("\n",
            "    ivec3 sourceWords = Frame[LUMINEL_SOURCES_ROW + light].xyz;",
            "    ivec3 low = (sourceWords << 16) >> 16;",
            "    ivec3 high = sourceWords >> 16;",
            "    first = vec3(low.x, high.x, low.y) / LUMINEL_SOURCE_STEPS;",
            "    last = vec3(high.y, low.z, high.z) / LUMINEL_SOURCE_STEPS;")),
            "the shader reads the ends as sourceRead here does: change both");
    }

    /**
     * A light's blocks aboard a ship as the shader reads them from the frame's block (light_blocks.glsl's
     * luminelAboardEnds and luminelAboardLevel): each end's x, y and z from the camera's block, then the level.
     */
    private static float[] sourceRead(ByteBuffer frame, int light) {
        int[] low = new int[3];
        int[] high = new int[3];
        for (int part = 0; part < 3; part++) {
            int packed = frame.getInt(SOURCES_AT + (4 * light + part) * Integer.BYTES);
            low[part] = packed << 16 >> 16;
            high[part] = packed >> 16;
        }
        float steps = LightBlocks.SOURCE_STEPS;
        return new float[] {low[0] / steps, high[0] / steps, low[1] / steps, high[1] / steps, low[2] / steps,
            high[2] / steps, frame.getInt(SOURCES_AT + (4 * light + 3) * Integer.BYTES)};
    }

    /**
     * A light's stand-in box as the shader reads it from the frame's block (light_blocks.glsl's luminelNearerBox): its
     * least and most block from the camera's block, or null for none.
     */
    private static int[] boxRead(ByteBuffer frame, int light) {
        int at = BOXES_AT + 2 * light * Integer.BYTES;
        int least = frame.getInt(at);
        int most = frame.getInt(at + Integer.BYTES);
        if ((least & LightBlocks.BOX_HELD) == 0) {
            return null;
        }
        int[] box = new int[6];
        for (int axis = 0; axis < 3; axis++) {
            box[axis] = (least >> 10 * axis & 1023) - LightBlocks.BOX_BIAS;
            box[axis + 3] = (most >> 10 * axis & 1023) - LightBlocks.BOX_BIAS;
        }
        return box;
    }

    /** luminelNearerBox: the lesser of a square distance and a place's square distance from the light's box. */
    private static float nearerBox(ByteBuffer frame, int light, float[] place, float distanceSquared) {
        int[] box = boxRead(frame, light);
        if (box == null) {
            return distanceSquared;
        }
        float outside = 0F;
        for (int axis = 0; axis < 3; axis++) {
            float past = Math.max(Math.max(box[axis] - place[axis], place[axis] - (box[axis + 3] + 1F)), 0F);
            outside += past * past;
        }
        return Math.min(distanceSquared, outside);
    }

    /**
     * A light's part of its blocks' light as the shader reads it from the frame's block, its place in the lights'
     * block given (light_blocks.glsl's luminelBlockPart), in 255ths.
     */
    private static int partRead(ByteBuffer frame, int light) {
        int word = light / 4;
        int bits = frame.getInt(PARTS_AT + word * Integer.BYTES);
        return bits >> (light - word * 4) * Byte.SIZE & 0xFF;
    }

    /**
     * A light's count as the shader reads it from the frame's block, its place in the lights' block given
     * (light_blocks.glsl's luminelCountsAs), in 255ths.
     */
    private static int countRead(ByteBuffer frame, int light) {
        int word = light / 2;
        int bits = frame.getInt(COUNTS_AT + word * Integer.BYTES);
        return bits >> (light - word * 2) * Short.SIZE & 0xFFFF;
    }

    /** A channel, by its shift, of a run's color that far along it, from 0 to 1. */
    private static float mixed(int[] run, int shift, float along) {
        float start = (run[0] >> shift & 0xFF) / 255F;
        float end = (run[1] >> shift & 0xFF) / 255F;
        return start + (end - start) * along;
    }

    /** A vec4's xyz from that byte of the lights' block: a light's end in view space, or its color. */
    private static Vector3f vectorAt(ByteBuffer block, int offset) {
        return new Vector3f(block.getFloat(offset), block.getFloat(offset + 4), block.getFloat(offset + 8));
    }

    /**
     * A light's color that far along its stretch, as the shader's luminelColorAlong reads it from its second w and
     * its color written.
     */
    private static Vector3f colorAlong(float secondW, Vector3f written, float along) {
        if (secondW < 1.5F) {
            return new Vector3f(written);
        }
        int bits = Float.floatToRawIntBits(secondW);
        float brightest = Math.max(written.x, Math.max(written.y, written.z));
        Vector3f other = new Vector3f(bits >> 16 & 0xFF, bits >> 8 & 0xFF, bits & 0xFF).div(255F).mul(brightest);
        boolean secondBrighter = (bits & LightBlocks.SECOND_BRIGHTER) != 0;
        Vector3f start = secondBrighter ? other : new Vector3f(written);
        Vector3f end = secondBrighter ? new Vector3f(written) : other;
        return start.lerp(end, along);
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
            AS_SET, gameLight, light -> -1, NO_SOURCES, tiled, new ScreenBounds());
    }

    /** Writes the lights from the test's view with that writer, in open sky, as {@link #write} does. */
    private static int writeWith(LightBlocks writer, ByteBuffer lights, TiledLights tiled, List<Light> written) {
        return writer.writeLights(lights, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, written,
            AS_SET, light -> OPEN_SKY, light -> -1, NO_SOURCES, tiled, new ScreenBounds());
    }

    /** The tiles' texture as written. */
    private static ByteBuffer texture(TiledLights tiled) {
        ByteBuffer texels = ByteBuffer.allocate(tiled.rows() * TiledLights.WIDTH * TiledLights.TEXEL_BYTES);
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
    private record Light(double x1, double y1, double z1, double x2, double y2, double z2, int color,
        float intensity, float reach, Vector3f facing, float fade, boolean shadows, float coneInner, float coneOuter,
        Ship ship, int endColor, float blockPart, BlockBox standInBox, float countsAs) implements DrawnLight {
        /** A light without shadows or a cone, in the world. */
        Light(double x1, double y1, double z1, double x2, double y2, double z2, int color, float intensity,
            float reach, Vector3f facing, float fade) {
            this(x1, y1, z1, x2, y2, z2, color, intensity, reach, facing, fade, false, OPEN_CONE, OPEN_CONE);
        }

        /** A light in the world. */
        Light(double x1, double y1, double z1, double x2, double y2, double z2, int color, float intensity,
            float reach, Vector3f facing, float fade, boolean shadows, float coneInner, float coneOuter) {
            this(x1, y1, z1, x2, y2, z2, color, intensity, reach, facing, fade, shadows, coneInner, coneOuter, null,
                color, 1F, null, 1F);
        }

        /** The same light aboard a ship. */
        Light aboard(Ship aboard) {
            return new Light(x1, y1, z1, x2, y2, z2, color, intensity, reach, facing, fade, shadows, coneInner,
                coneOuter, aboard, endColor, blockPart, standInBox, countsAs);
        }

        /** The same light, its color running to that at its second end. */
        Light runningTo(int end) {
            return new Light(x1, y1, z1, x2, y2, z2, color, intensity, reach, facing, fade, shadows, coneInner,
                coneOuter, ship, end, blockPart, standInBox, countsAs);
        }

        /** The same light standing in for that part of its blocks' light. */
        Light parted(float part) {
            return new Light(x1, y1, z1, x2, y2, z2, color, intensity, reach, facing, fade, shadows, coneInner,
                coneOuter, ship, endColor, part, standInBox, countsAs);
        }

        /** The same light counting as that many lights. */
        Light counted(float lights) {
            return new Light(x1, y1, z1, x2, y2, z2, color, intensity, reach, facing, fade, shadows, coneInner,
                coneOuter, ship, endColor, blockPart, standInBox, lights);
        }

        /** The same light standing in for that box, its blocks taken from the camera's block. */
        Light boxed(int x1, int y1, int z1, int x2, int y2, int z2) {
            int x = (int) Math.floor(CAMERA.x);
            int y = (int) Math.floor(CAMERA.y);
            int z = (int) Math.floor(CAMERA.z);
            return new Light(this.x1, this.y1, this.z1, this.x2, this.y2, this.z2, color, intensity, reach, facing,
                fade, shadows, coneInner, coneOuter, ship, endColor, blockPart,
                BlockBox.of(x + x1, y + y1, z + z1, x + x2, y + y2, z + z2), countsAs);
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
