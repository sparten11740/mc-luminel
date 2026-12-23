package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.BlockCells;
import dev.luminel.lights.DrawnLight;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * Whether a pixel lies on the face of a block a light standing in lies in, as luminel:depth_lights.glsl asks the table
 * of those blocks (onLightsOwnBlock, from {@link OwnBlocks}), its blocks found as the shader finds them, mirrored: on
 * every face of a consumer's strips' blocks, joints and ends too, and on none of the floor or wall they lie on, seen
 * from near and far, askew, through the depth's error, and by a block's edge with the next face's normal; each answered
 * as the walk of the pixel's lights asked it before, light by light, which the table took over.
 */
class OwnBlockTest {
    /**
     * How far inside a block a light must lie to be in it, how far a pixel steps to find its block, in blocks, and how
     * near a light the walk asked whether it lay in a pixel's block.
     */
    private static final float IN_BLOCK = 1 / 64F;
    private static final float FACE_STEP = 1 / 16F;
    private static final float THIN_STEP = 1 / 32F;
    /**
     * The step on along the view ray, so many steps of a 24-bit depth, each 2^-24 over the game's near plane times the
     * distance squared, at most a 64th; the distances a face is seen from, in blocks; and how many steps a pixel's
     * depth may lie off its plane, either way.
     */
    private static final float RAY_STEPS = 32;
    private static final float DEPTH_STEP = 5.96e-8F / 0.05F;
    private static final float RAY_STEP_MOST = 1 / 64F;
    private static final float[] SEEN_FROM = {1, 3, 10, 20};
    private static final float DEPTH_ERROR_STEPS = 5;
    /** A pixel's width per block of distance, at the game's 70-degree view on the play tests' 960 rows. */
    private static final float PIXEL = 2 * (float) Math.tan(Math.toRadians(35)) / 960;
    /** A bar's thickness, its light's height over the face it lies on, and a corner strip's light out of its edge. */
    private static final float BAR = 1 / 16F;
    private static final float OVER = 1 / 32F;
    private static final float CORNER = 1 / 16F + 0.25F / (float) Math.sqrt(2);
    /** How far apart the pixels along a face are tried, in blocks. */
    private static final float APART = 1 / 512F;
    private static final float WALK_ASKED = 2F;
    /** How far off a block's face a stretch must pass for the reference to be sure which side, in blocks. */
    private static final double SURE = 1e-4;
    /** The camera, at the middle of the world's least block, so a block's offset from it is its place. */
    private static final double CAMERA = 0.5;
    private static final Vector3f UP = new Vector3f(0, 1, 0);
    private static final Vector3f EAST = new Vector3f(1, 0, 0);
    private static final Vector3f SOUTH = new Vector3f(0, 0, 1);

    @Test
    void theShaderAsksAsHere() throws IOException {
        String gameLight = shader("game_light.glsl");
        for (String held : new String[] {"const float LUMINEL_FACE_BLOCK_STEP = 1.0 / 16.0;",
            "const float LUMINEL_FACE_BLOCK_ON_STEPS = 32.0;", "const float LUMINEL_FACE_BLOCK_ON_MOST = 1.0 / 64.0;",
            "const float LUMINEL_DEPTH_STEP_ALONG = 2.0 * LUMINEL_DEPTH_TILT;",
            "const float LUMINEL_SURFACE_BLOCK_STEP = 1.0 / 32.0;", "    float far = length(position);",
            "    float on = min(LUMINEL_FACE_BLOCK_ON_STEPS * LUMINEL_DEPTH_STEP_ALONG * far * far, "
                + "LUMINEL_FACE_BLOCK_ON_MOST);",
            "    return position * (on / far);",
            "    vec3 stepped = mat3(viewToWorld) * (luminelStepOn(position) - normal * behind);",
            "    return ivec3(floor(place + stepped));", "    if (extent.z >= extent.x && extent.z >= extent.y) {",
            "        return worldNormal.z < 0.0 ? 3 : 2;", "    if (extent.x >= extent.y) {",
            "        return worldNormal.x < 0.0 ? 5 : 4;", "    return worldNormal.y < 0.0 ? 1 : 0;"}) {
            assertTrue(gameLight.contains(held), "game_light.glsl holds: " + held);
        }
        assertTrue(shader("lighting.glsl").contains("const float LUMINEL_DEPTH_TILT = 5.96e-8 / 0.1;"),
            "a depth's step tilts a normal by half of what it moves a surface along the view ray");
        String depthLights = shader("depth_lights.glsl");
        for (String held : new String[] {
            "    ivec3 block = luminelFaceBlock(position, normal, viewToWorld, cameraFraction, "
                + "LUMINEL_FACE_BLOCK_STEP);",
            "    if (luminelOwnBlock(block, LUMINEL_OWN_LIES_IN)) {",
            "    ivec3 thin = luminelFaceBlock(position, normal, viewToWorld, cameraFraction, "
                + "LUMINEL_SURFACE_BLOCK_STEP);",
            "    return thin != block",
            "        && luminelOwnBlock(thin, LUMINEL_OWN_BEHIND + luminelSideBehind(mat3(viewToWorld) * normal));",
            "        sum.onLightsBlock = onLightsOwnBlock(lit.position, lit.normal, viewToWorld);"}) {
            assertTrue(depthLights.contains(held), "depth_lights.glsl holds: " + held);
        }
        String faceNormal = "shadingNormal(pixel, depth, position, viewToWorld, luminelMayBeBlockFace(position, "
            + "viewToWorld,\n        intBitsToFloat(Frame[6].xyz), intBitsToFloat(Frame[7].xyz)), facesAxis);";
        assertTrue(depthLights.contains("    lit.normal = " + faceNormal)
            && depthLights.contains("    vec3 normal = " + faceNormal
                + "\n    return onLightsOwnBlock(position, normal, viewToWorld);"),
            "the half composite finds a pixel's block by the normal the fill shades it by");
        for (String held : new String[] {String.join("\n",
            "bool ownSkipped() {",
            "    return (Frame[1].z & LUMINEL_OWN_SHADED) == 0;",
            "}"), String.join("\n",
            "    if (skip) {",
            "        bits &= ~Frame[LUMINEL_STANDING_IN_ROW + word / 4][word - word / 4 * 4];",
            "    }"),
            "    bool skip = sum.onLightsBlock && ownSkipped();", String.join("\n",
            "    if (!ownSkipped() || luminelAboardSources()) {",
            "        return false;",
            "    }",
            "    LuminelLightWords lights = luminelLightsAt(position);",
            "    for (int word = 0; word < luminelWords(); word++) {",
            "        if (wordSkipping(lights, word, 0, true) != 0) {",
            "            return false;",
            "        }",
            "    }"), String.join("\n",
            "    if (whole || weight <= 0.0) {",
            "#ifdef OWN_SKIP",
            "        if (shownAsIs(pixel, depth, position, viewToWorld)) {",
            "            discard;",
            "        }")}) {
            assertTrue(depthLights.contains(held), "the skip holds back off, aboard a ship, and where a light not "
                + "standing in is in the pixel's cell; the play tests' bit turns it off: " + held);
        }
        String lightBlocks = shader("light_blocks.glsl");
        for (String held : new String[] {"const int LUMINEL_OWN_ACROSS = " + OwnBlocks.ACROSS + ";",
            "const int LUMINEL_OWN_UP_DOWN = " + OwnBlocks.UP_DOWN + ";", "const uint LUMINEL_OWN_HASH = 0x9E3779B1u;",
            "const int LUMINEL_OWN_LIES_IN = " + OwnBlocks.LIES_IN + ";",
            "const int LUMINEL_OWN_BEHIND = " + OwnBlocks.BEHIND_SIDE + ";",
            "    int key = (kind << 29) | (at.y << 20) | (at.z << 10) | at.x;",
            "    uint mixed = uint(key) * LUMINEL_OWN_HASH;",
            "    int slot = int(mixed ^ (mixed >> 16u)) & (slots - 1);",
            "    for (int probe = 0; probe < Frame[79].w; probe++) {",
            "            Frame[79].y + slot / LUMINEL_TILE_ROW), 0));",
            "        slot = (slot + 1) & (slots - 1);"}) {
            assertTrue(lightBlocks.contains(held), "light_blocks.glsl holds: " + held);
        }
        assertEquals(OwnBlocks.key(-OwnBlocks.ACROSS, -OwnBlocks.UP_DOWN, -OwnBlocks.ACROSS, OwnBlocks.LIES_IN),
            1 << 29, "a key's offsets are kept positive, its kind in the top three bits");
        assertEquals(1 / 64.0, OwnBlocks.IN_BLOCK);
        assertEquals(FACE_STEP, (float) OwnBlocks.BEHIND, "a light behind a thin face lies within a face's step");
    }

    @Test
    void aFrameFillsTheTableOnlyForAShaderStandingInAndThePlayTestsBitTurnsTheSkipOff() throws IOException {
        String lights = Files.readString(Path.of(System.getProperty("luminel.sources"))
            .resolve("main/java/dev/luminel/render/DepthLights.java")).replace("\r\n", "\n");
        assertTrue(lights.contains(String.join("\n",
            "        if (gpu.drawnBy(shading).standsIn()) {",
            "            ownBlocks.frame(drawnAt -> blocks.forEachWritten(taken, drawnAt), camera.x, camera.y, "
                + "camera.z);",
            "        } else {",
            "            ownBlocks.none();",
            "        }")), "the table only where the GPU draws by a shader standing lights in, so a fallback's fill"
            + " lights what the composite would let go");
        assertTrue(lights.indexOf("gpu.drawnBy(shading)") < lights.indexOf("writeBlocks(frame, count, "),
            "the table filled before the frame's block is written");
        assertTrue(lights.contains("| (ownSkipOn ? 0 : LightBlocks.OWN_SHADED) |"),
            "the play tests' switch off sets the bit shading a light's own block with the lights standing in");
        assertTrue(lights.contains(" ownBlocks.composite(ownSkipOn));")
            && lights.indexOf("ownBlocks.composite(ownSkipOn)") > lights.indexOf("ownBlocks.frame("),
            "the pass puts its kept pixels together by the composite the table, once filled, and the switch ask for");
    }

    /** Each tree draws by the composite the pass names, 1.21.1 by the shader loaded for it. */
    @Test
    void eachTreeDrawsByTheCompositeThePassNames() throws IOException {
        Path sources = Path.of(System.getProperty("luminel.sources"));
        String older = Files.readString(sources.resolve("1.21.1/java/dev/luminel/render/DepthLightRenderer.java"));
        String shaders = Files.readString(sources.resolve("1.21.1/java/dev/luminel/render/LightShaders.java"));
        String newer = Files.readString(sources.resolve("1.21.11/java/dev/luminel/render/DepthLightRenderer.java"));
        assertTrue(older.contains("LightShaders.half(shading, pass.reads(), pass.composite()),")
            && shaders.contains("case OWN_SKIP_COMPOSITE -> ownSkipComposite;"), "1.21.1");
        assertTrue(newer.contains("LightPipelines.half(pass.shading(), pass.reads(), pass.composite())"), "1.21.11");
    }

    /**
     * The lean composite holds none of the skip's code nor reads the surface grid it takes its normal by; beside
     * {@link ShaderContract#OWN_SKIP_DEFINE} it holds both.
     */
    @Test
    void onlyTheOwnSkipCompositeHoldsTheSkip() throws IOException {
        Set<String> lean = new HashSet<>(ShaderDeclarations.litPointDefines());
        lean.add(ShaderContract.HALF_COMPOSITE_DEFINE);
        Set<String> skipping = new HashSet<>(lean);
        skipping.add(ShaderContract.OWN_SKIP_DEFINE);
        for (Set<String> defines : List.of(lean, skipping)) {
            ShaderDeclarations composite = ShaderDeclarations.of("depth_lights.fsh", defines);
            boolean skips = defines == skipping;
            assertEquals(skips, composite.wordsReached().contains("shownAsIs"), "the skip, under " + defines);
            assertEquals(skips, composite.samplersRead().contains(ShaderContract.SURFACE_SAMPLER),
                "the surface grid, under " + defines);
        }
    }

    @Test
    void aStretchIsInABlockWhereverItPassesInsideItAsTheWalkAskedIt() {
        Random random = new Random(7);
        int inside = 0;
        int tried = 0;
        for (int at = 0; at < 200_000; at++) {
            float[] start = new float[3];
            float[] end = new float[3];
            for (int axis = 0; axis < 3; axis++) {
                start[axis] = -1 + 3 * random.nextFloat();
                end[axis] = random.nextInt(4) == 0 ? start[axis] : -1 + 3 * random.nextFloat();
            }
            Boolean sure = clipped(start, end);
            if (sure != null) {
                boolean in = inFaceBlock(new Vector3f(), new Vector3f(start), new Vector3f(end));
                assertEquals(sure, in, "from " + new Vector3f(start) + " to " + new Vector3f(end));
                double[] ends = {start[0], start[1], start[2], end[0], end[1], end[2]};
                assertEquals(in, (OwnBlocks.kinds(ends, 0, 1, new int[3]) & 1) != 0, "the table's rule alike");
                inside += in ? 1 : 0;
                tried++;
            }
        }
        assertTrue(inside > tried / 10 && inside < tried * 9 / 10, inside + " of " + tried + " pass inside");
        Vector3f corner = new Vector3f();
        assertFalse(inFaceBlock(corner, new Vector3f(-1, 1, 0.5F), new Vector3f(2, 1, 0.5F)), "lying on a face");
        assertTrue(inFaceBlock(corner, new Vector3f(-1, 1 - IN_BLOCK, 0.5F), new Vector3f(2, 1 - IN_BLOCK, 0.5F)),
            "a 64th inside");
        assertFalse(inFaceBlock(corner, new Vector3f(0.5F, 1, 0.5F), new Vector3f(0.5F, 1, 0.5F)), "a point on a face");
        assertTrue(inFaceBlock(corner, new Vector3f(0.5F, 0.5F, 0.5F), new Vector3f(0.5F, 0.5F, 0.5F)), "a point");
    }

    @Test
    void oneLightAlongARunLiesInEachOfItsBlocksToItsEnds() {
        Shape run = new Shape(List.of(stretch(0, OVER, 0.5F, 5, OVER, 0.5F)));
        floorRun(run, 0, 5);
        run.assertSeen();
    }

    @Test
    void piecesMeetingOnABorderEachLieInTheirOwnBlocks() {
        Shape run = new Shape(List.of(stretch(0, OVER, 0.5F, 2, OVER, 0.5F), stretch(2, OVER, 0.5F, 4, OVER, 0.5F),
            stretch(4, OVER, 0.5F, 5, OVER, 0.5F)));
        floorRun(run, 0, 5);
        run.face(new Vector3f(5, 0.05F, 0.5F), new Vector3f(5, 0.95F, 0.5F), new Vector3f(-1, 0, 0), false);
        run.assertSeen();
    }

    @Test
    void aRunOnAWallLiesInItsBlocksAndNotInTheWall() {
        Shape run = new Shape(List.of(stretch(0, 0.5F, OVER, 3, 0.5F, OVER), stretch(3, 0.5F, OVER, 4, 0.5F, OVER)));
        run.face(new Vector3f(0, 0.5F, BAR), new Vector3f(4, 0.5F, BAR), SOUTH, true);
        run.face(new Vector3f(0, 0.3F, 0), new Vector3f(4, 0.3F, 0), SOUTH, false);
        run.face(new Vector3f(0, 0.7F, 0), new Vector3f(4, 0.7F, 0), SOUTH, false);
        run.assertSeen();
    }

    @Test
    void aBendOnOneFaceLiesInItsBlockAndOnToTheNext() {
        float in = 7 / 16F;
        float out = 9 / 16F;
        Shape bend = new Shape(List.of(stretch(-2, OVER, 0.5F, out, OVER, 0.5F),
            stretch(0.5F, OVER, in, 0.5F, OVER, 3)));
        bend.face(new Vector3f(-2, BAR, 0.5F), new Vector3f(out, BAR, 0.5F), UP, true);
        bend.face(new Vector3f(0.5F, BAR, in), new Vector3f(0.5F, BAR, 3), UP, true);
        bend.face(new Vector3f(-2, 0, 0.3F), new Vector3f(1, 0, 0.3F), UP, false);
        bend.face(new Vector3f(0.7F, 0, 0), new Vector3f(0.7F, 0, 3), UP, false);
        bend.assertSeen();
    }

    @Test
    void anInsideCornerLiesInItsBlockNotTheFloorNorTheWall() {
        Shape corner = new Shape(List.of(stretch(0.5F, OVER, 2, 0.5F, OVER, 0), stretch(0.5F, 0, OVER, 0.5F, 2, OVER)));
        corner.face(new Vector3f(0.5F, BAR, 0), new Vector3f(0.5F, BAR, 2), UP, true);
        corner.face(new Vector3f(0.5F, 0, BAR), new Vector3f(0.5F, 2, BAR), SOUTH, true);
        corner.face(new Vector3f(0.3F, 0, 0), new Vector3f(0.3F, 0, 2), UP, false);
        corner.face(new Vector3f(0.3F, 0, 0), new Vector3f(0.3F, 2, 0), SOUTH, false);
        corner.assertSeen();
    }

    @Test
    void anOutsideCornerLiesInBothStripsBlocksNotTheBlockTheyWrap() {
        Shape corner = new Shape(List.of(stretch(-2, 1 + OVER, 0.5F, 1, 1 + OVER, 0.5F),
            stretch(1 + OVER, 1, 0.5F, 1 + OVER, -1, 0.5F)));
        corner.face(new Vector3f(-2, 1 + BAR, 0.5F), new Vector3f(1, 1 + BAR, 0.5F), UP, true);
        corner.face(new Vector3f(1, 1, 0.5F), new Vector3f(1, 1 + BAR, 0.5F), EAST, true);
        corner.face(new Vector3f(1 + BAR, -1, 0.5F), new Vector3f(1 + BAR, 1, 0.5F), EAST, true);
        corner.face(new Vector3f(1, 1, 0.5F), new Vector3f(1 + BAR, 1, 0.5F), UP, true);
        corner.face(new Vector3f(-2, 1, 0.3F), new Vector3f(1, 1, 0.3F), UP, false);
        corner.face(new Vector3f(1, -1, 0.3F), new Vector3f(1, 1, 0.3F), EAST, false);
        corner.assertSeen();
    }

    @Test
    void aCornerStripsLightOutOfItsEdgeLiesInItsBlocksNotTheFloorNorTheWall() {
        Shape corner = new Shape(List.of(stretch(0, CORNER, CORNER, 4, CORNER, CORNER),
            stretch(4, CORNER, CORNER, 5, CORNER, CORNER)));
        corner.face(new Vector3f(0, 2 * BAR, BAR), new Vector3f(5, 2 * BAR, BAR), UP, true);
        corner.face(new Vector3f(0, BAR, 2 * BAR), new Vector3f(5, BAR, 2 * BAR), SOUTH, true);
        corner.face(new Vector3f(0, 0, 0.4F), new Vector3f(5, 0, 0.4F), UP, false);
        corner.face(new Vector3f(0, 0.4F, 0), new Vector3f(5, 0.4F, 0), SOUTH, false);
        corner.assertSeen();
    }

    @Test
    void aPieceJoinedDiagonallyLiesInEveryBlockItCrossesAndNeverTheFloorNorTheWall() {
        Shape floor = new Shape(List.of(stretch(0, OVER, 0.5F, 1.5F, OVER, 2)));
        floor.face(new Vector3f(0, BAR, 0.5F), new Vector3f(1, BAR, 0.5F), UP, true);
        floor.face(new Vector3f(1.5F, BAR, 1), new Vector3f(1.5F, BAR, 2), UP, true);
        floor.face(new Vector3f(1, BAR, 0.5F), new Vector3f(2, BAR, 0.5F), UP, false);
        floor.face(new Vector3f(-1, 0, 0.3F), new Vector3f(3, 0, 0.3F), UP, false);
        floor.face(new Vector3f(0.3F, 0, -1), new Vector3f(0.3F, 0, 3), UP, false);
        floor.assertSeen();
        Shape up = new Shape(List.of(stretch(0.5F, OVER, 2, 0.5F, 2, OVER), stretch(0, OVER, 0.5F, 2.5F, 1.5F, OVER)));
        up.face(new Vector3f(0.3F, 0, -1), new Vector3f(0.3F, 0, 3), UP, false);
        up.face(new Vector3f(-1, 0, 0.7F), new Vector3f(3, 0, 0.7F), UP, false);
        up.face(new Vector3f(0.3F, -1, 0), new Vector3f(0.3F, 3, 0), SOUTH, false);
        up.face(new Vector3f(-1, 0.7F, 0), new Vector3f(3, 0.7F, 0), SOUTH, false);
        up.assertSeen();
    }

    @Test
    void aPixelByABlocksEdgeWithTheNextFacesNormalStillFindsItsBlock() {
        Vector3f north = new Vector3f(0, 0, -1);
        Shape lamps = new Shape(List.of(stretch(0, 0.5F, 0.5F, 3, 0.5F, 0.5F)));
        lamps.face(new Vector3f(0, 1, 0), new Vector3f(3, 1, 0), UP, north, true);
        lamps.face(new Vector3f(0, 1, 1), new Vector3f(3, 1, 1), UP, SOUTH, true);
        lamps.assertSeen();
        Shape lying = new Shape(List.of(stretch(-2, 1 + OVER, 0.5F, 3, 1 + OVER, 0.5F)));
        lying.face(new Vector3f(0, 1, 0), new Vector3f(1, 1, 0), UP, north, false);
        lying.face(new Vector3f(0, 1, 1), new Vector3f(1, 1, 1), UP, SOUTH, false);
        lying.face(new Vector3f(0, 1, 0), new Vector3f(1, 1, 0), north, UP, false);
        lying.assertSeen();
    }

    @Test
    void theTableAnswersAsTheWalkForALightAlongAFaceOrThroughIt() {
        Random random = new Random(11);
        int own = 0;
        int tried = 0;
        for (int at = 0; at < 40_000; at++) {
            int axis = random.nextInt(3);
            float sign = random.nextBoolean() ? 1 : -1;
            Vector3f normal = new Vector3f().setComponent(axis, sign);
            int block = random.nextInt(3);
            float depth = random.nextBoolean() ? 0 : BAR;
            Vector3f place = new Vector3f(3 * random.nextFloat(), 3 * random.nextFloat(), 3 * random.nextFloat())
                .setComponent(axis, sign > 0 ? block + depth : block + 1 - depth);
            Stretch light = alongOrThrough(random, axis, block);
            Boolean table = sure(light, place, normal, true);
            Boolean walk = sure(light, place, normal, false);
            if (table != null && walk != null) {
                assertEquals(walk, table, light + " at " + place + " facing " + normal);
                own += table ? 1 : 0;
                tried++;
            }
        }
        assertTrue(own > tried / 20 && own < tried * 19 / 20, own + " of " + tried + " on a light's own block");
    }

    /**
     * A light by a block along an axis: a point or a stretch level along it, deep in the block, in its first or last
     * sixteenth or past it, or a stretch running through the block along it.
     */
    private static Stretch alongOrThrough(Random random, int axis, int block) {
        Vector3f start = new Vector3f(-1 + 5 * random.nextFloat(), -1 + 5 * random.nextFloat(),
            -1 + 5 * random.nextFloat());
        Vector3f end = random.nextInt(4) == 0 ? new Vector3f(start)
            : new Vector3f(-1 + 5 * random.nextFloat(), -1 + 5 * random.nextFloat(), -1 + 5 * random.nextFloat());
        float[] levels = {OVER, 1 - OVER, BAR / 2, 1 - BAR / 2, 2 * BAR, 1 - 2 * BAR, random.nextFloat()};
        float level = block - 1 + random.nextInt(3) + levels[random.nextInt(levels.length)];
        if (random.nextInt(5) == 0) {
            end.set(start).setComponent(axis, start.get(axis) + 4);
            start.setComponent(axis, start.get(axis) - 2);
        } else {
            start.setComponent(axis, level);
            end.setComponent(axis, level);
        }
        return new Stretch(start, end);
    }

    /**
     * Whether a pixel seen straight on lies on a light's own block by the table or the walk, or null where moving the
     * light a hair along any axis changes that answer, as floats can tip it.
     */
    private static Boolean sure(Stretch light, Vector3f place, Vector3f normal, boolean table) {
        boolean answer = answer(light, place, normal, table);
        for (int nudge = 0; nudge < 6; nudge++) {
            Vector3f moved = new Vector3f().setComponent(nudge / 2, (float) (nudge % 2 == 0 ? -SURE : SURE));
            Stretch nudged = new Stretch(new Vector3f(light.start()).add(moved), new Vector3f(light.end()).add(moved));
            if (answer(nudged, place, normal, table) != answer) {
                return null;
            }
        }
        return answer;
    }

    private static boolean answer(Stretch light, Vector3f place, Vector3f normal, boolean table) {
        Shape shape = new Shape(List.of(light));
        Vector3f straight = new Vector3f(normal).negate();
        return table ? shape.ownBlock(place, normal, straight, 3) : shape.walked(place, normal, straight, 3);
    }

    /** A run's bars lying on the floor along x from one block's border to another's, and the floor round them. */
    private static void floorRun(Shape run, float from, float to) {
        run.face(new Vector3f(from, BAR, 0.5F), new Vector3f(to, BAR, 0.5F), UP, true);
        run.face(new Vector3f(from, BAR, 0.47F), new Vector3f(to, BAR, 0.47F), UP, true);
        run.face(new Vector3f(from, 0, 0.3F), new Vector3f(to, 0, 0.3F), UP, false);
        run.face(new Vector3f(from, 0, 0.7F), new Vector3f(to, 0, 0.7F), UP, false);
        run.face(new Vector3f(from - 0.5F, 0, 0.5F), new Vector3f(from - APART, 0, 0.5F), UP, false);
        run.face(new Vector3f(to + APART, 0, 0.5F), new Vector3f(to + 0.5F, 0, 0.5F), UP, false);
    }

    private static Stretch stretch(float x0, float y0, float z0, float x1, float y1, float z1) {
        return new Stretch(new Vector3f(x0, y0, z0), new Vector3f(x1, y1, z1));
    }

    /** A light standing in, from one end to the other, in blocks. */
    private record Stretch(Vector3f start, Vector3f end) {
        double[] ends() {
            return new double[] {start.x, start.y, start.z, end.x, end.y, end.z};
        }

        DrawnLight drawn() {
            return new HeldEndsTest.Strip(ends(), BlockCells.NONE, true);
        }
    }

    /**
     * Lights standing in and the faces seen round them, each a line of pixels with its normal and whether it lies on a
     * light's own block: every pixel along it seen from each distance straight on and askew from each side, its depth
     * off by the depth's error either way, but those within a pixel and that error of a face whose answer differs,
     * where the step on along the view ray may take a pixel for that face's block.
     */
    private static final class Shape {
        private final List<Stretch> lights;
        private final OwnBlocks table = new OwnBlocks();
        private final List<String> wrong = new ArrayList<>();
        private int seen;

        Shape(List<Stretch> lights) {
            this.lights = lights;
            table.frame(drawnAt -> lights.forEach(light -> drawnAt.accept(light.drawn(), light.ends())), CAMERA,
                CAMERA, CAMERA);
        }

        void face(Vector3f from, Vector3f to, Vector3f normal, boolean own) {
            face(from, to, normal, normal, own);
        }

        /** A line of pixels on a face, each shaded by a normal that may be the next face's, as by a block's edge. */
        void face(Vector3f from, Vector3f to, Vector3f facing, Vector3f normal, boolean own) {
            int steps = Math.max(1, Math.round(from.distance(to) / APART));
            for (float far : SEEN_FROM) {
                for (int step = 0; step < steps; step++) {
                    look(new Vector3f(from).lerp(to, (step + 0.5F) / steps), facing, normal, far, own);
                }
            }
        }

        /** Tries a pixel seen from so far off along every ray, unless the face a pixel off answers otherwise. */
        private void look(Vector3f place, Vector3f facing, Vector3f normal, float far, boolean own) {
            if (!nearOther(place, facing, PIXEL * far + depthError(far), own)) {
                rays(facing).forEach(ray -> see(place, normal, ray, far, own));
            }
        }

        /** Whether the face so near a pixel, either way along either axis, answers otherwise. */
        private boolean nearOther(Vector3f place, Vector3f facing, float reach, boolean own) {
            Vector3f straight = new Vector3f(facing).negate();
            for (Vector3f side : sides(facing)) {
                Vector3f off = new Vector3f(side).mul(reach);
                if (eitherOtherwise(new Vector3f(place).add(off), facing, straight, own)
                    || eitherOtherwise(new Vector3f(place).sub(off), facing, straight, own)) {
                    return true;
                }
            }
            return false;
        }

        /** Whether the table or the walk answers otherwise at a pixel seen straight on with no step along the ray. */
        private boolean eitherOtherwise(Vector3f place, Vector3f facing, Vector3f straight, boolean own) {
            return ownBlock(place, facing, straight, 0) != own || walked(place, facing, straight, 0) != own;
        }

        /** Tries a pixel seen along a ray from so far off, its depth off by the depth's error either way and not. */
        private void see(Vector3f place, Vector3f normal, Vector3f ray, float far, boolean own) {
            for (int off = -1; off <= 1; off++) {
                Vector3f read = new Vector3f(ray).mul(off * depthError(far)).add(place);
                seen++;
                if (ownBlock(read, normal, ray, far) != own) {
                    wrong.add(read + " seen along " + ray + " from " + far + (own ? " lies on no light's block"
                        : " lies on a light's block"));
                }
                if (walked(read, normal, ray, far) != own) {
                    wrong.add(read + " seen along " + ray + " from " + far + " answered otherwise by the walk");
                }
            }
        }

        void assertSeen() {
            assertTrue(wrong.isEmpty(), wrong.size() + " of " + seen + " pixels wrong, as " + wrong.subList(0,
                Math.min(5, wrong.size())));
        }

        /**
         * Whether a pixel lies on a light's own block as onLightsOwnBlock asks the table, seen from so far off (0 for
         * no step on along the ray).
         */
        private boolean ownBlock(Vector3f place, Vector3f normal, Vector3f ray, float far) {
            return onOwnBlock(table, place, normal, ray, far);
        }

        /**
         * Whether a light lies in the block of a pixel's surface, as the walk asked each light near enough, the pixel
         * seen from so far off (0 for no step on along the ray).
         */
        private boolean walked(Vector3f place, Vector3f normal, Vector3f ray, float far) {
            for (Stretch light : lights) {
                Vector3f nearest = nearest(place, light.start(), light.end());
                if (nearest.distance(place) < WALK_ASKED && inOwnBlock(fromBlock(place, normal, ray, far,
                    FACE_STEP), fromBlock(place, normal, ray, far, THIN_STEP), new Vector3f(light.start()).sub(place),
                    new Vector3f(light.end()).sub(place), new Vector3f(nearest).sub(place).dot(normal) < 0)) {
                    return true;
                }
            }
            return false;
        }
    }

    /** A face's two axes, along its plane. */
    private static Vector3f[] sides(Vector3f normal) {
        Vector3f across = Math.abs(normal.x) > 0.5F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        return new Vector3f[] {across, new Vector3f(normal).cross(across)};
    }

    /** The ways a face is seen: straight on, and askew from either side along both its axes, steep and shallow. */
    private static List<Vector3f> rays(Vector3f normal) {
        List<Vector3f> rays = new ArrayList<>(List.of(new Vector3f(normal).negate()));
        for (float lean : new float[] {1, -1, 3, -3}) {
            for (Vector3f side : sides(normal)) {
                rays.add(new Vector3f(side).mul(lean).sub(normal).normalize());
            }
        }
        return rays;
    }

    /**
     * Whether a pixel lies on a light's own block as onLightsOwnBlock asks a table, its blocks found by a face's step
     * and a thin model's as luminelFaceBlock finds them, the camera's block the world's least corner.
     */
    private static boolean onOwnBlock(OwnBlocks table, Vector3f place, Vector3f normal, Vector3f ray, float far) {
        int[] block = faceBlock(place, normal, ray, far, FACE_STEP);
        if (table.holds(block[0], block[1], block[2], OwnBlocks.LIES_IN)) {
            return true;
        }
        int[] thin = faceBlock(place, normal, ray, far, THIN_STEP);
        return !Arrays.equals(thin, block)
            && table.holds(thin[0], thin[1], thin[2], OwnBlocks.BEHIND_SIDE + sideBehind(normal));
    }

    /** luminelFaceBlock: the block a place belongs to, stepped back and on along a ray from so far off. */
    private static int[] faceBlock(Vector3f place, Vector3f normal, Vector3f ray, float far, float behind) {
        Vector3f stepped = new Vector3f(ray).mul(rayStep(far)).sub(new Vector3f(normal).mul(behind)).add(place);
        return new int[] {(int) Math.floor(stepped.x), (int) Math.floor(stepped.y), (int) Math.floor(stepped.z)};
    }

    /** luminelSideBehind: the side of its block a face lies before, down, up, north, south, west or east. */
    private static int sideBehind(Vector3f normal) {
        Vector3f extent = new Vector3f(normal).absolute();
        if (extent.z >= extent.x && extent.z >= extent.y) {
            return normal.z < 0 ? 3 : 2;
        }
        if (extent.x >= extent.y) {
            return normal.x < 0 ? 5 : 4;
        }
        return normal.y < 0 ? 1 : 0;
    }

    /** The step on along the view ray for a pixel so far off, in blocks. */
    private static float rayStep(float far) {
        return Math.min(RAY_STEPS * DEPTH_STEP * far * far, RAY_STEP_MOST);
    }

    /** How far along the view ray a pixel so far off may lie off its plane, in blocks. */
    private static float depthError(float far) {
        return DEPTH_ERROR_STEPS * DEPTH_STEP * far * far;
    }

    /**
     * luminelFromFaceBlock: where a place lies from the least corner of its block, stepped back and on along a ray
     * from so far off.
     */
    private static Vector3f fromBlock(Vector3f place, Vector3f normal, Vector3f ray, float far, float behind) {
        Vector3f stepped = new Vector3f(ray).mul(rayStep(far)).sub(new Vector3f(normal).mul(behind)).add(place);
        return new Vector3f(place).sub((float) Math.floor(stepped.x), (float) Math.floor(stepped.y),
            (float) Math.floor(stepped.z));
    }

    /** luminelInOwnBlock. */
    private static boolean inOwnBlock(Vector3f fromBlock, Vector3f fromThinBlock, Vector3f toStart, Vector3f toEnd,
        boolean behind) {
        return inFaceBlock(fromBlock, toStart, toEnd) || behind && inFaceBlock(fromThinBlock, toStart, toEnd);
    }

    /** luminelInFaceBlock. */
    private static boolean inFaceBlock(Vector3f fromBlock, Vector3f toStart, Vector3f toEnd) {
        Vector3f middle = new Vector3f(toStart).add(toEnd).mul(0.5F).add(fromBlock).sub(0.5F, 0.5F, 0.5F);
        Vector3f halfway = new Vector3f(toEnd).sub(toStart).mul(0.5F);
        Vector3f spread = new Vector3f(halfway).absolute();
        Vector3f crossed = new Vector3f(middle).cross(halfway).absolute();
        float inner = 0.5F - IN_BLOCK;
        return Math.abs(middle.x) <= inner + spread.x && Math.abs(middle.y) <= inner + spread.y
            && Math.abs(middle.z) <= inner + spread.z && crossed.x <= inner * (spread.y + spread.z)
            && crossed.y <= inner * (spread.z + spread.x) && crossed.z <= inner * (spread.x + spread.y);
    }

    /**
     * Whether a stretch from a block's least corner passes at least IN_BLOCK inside it, clipped slab by slab, a level
     * axis wholly in or out; null where it passes within SURE of a face either way, as float can tip that.
     */
    private static Boolean clipped(float[] start, float[] end) {
        boolean near = within(start, end, IN_BLOCK - SURE) != within(start, end, IN_BLOCK + SURE);
        return near ? null : within(start, end, IN_BLOCK);
    }

    private static boolean within(float[] start, float[] end, double in) {
        double enters = 0;
        double leaves = 1;
        for (int axis = 0; axis < 3; axis++) {
            double along = end[axis] - start[axis];
            double low = in - start[axis];
            double high = 1 - in - start[axis];
            if (along == 0) {
                enters = low <= 0 && high >= 0 ? enters : 2;
            } else {
                enters = Math.max(enters, Math.min(low / along, high / along));
                leaves = Math.min(leaves, Math.max(low / along, high / along));
            }
        }
        return enters <= leaves;
    }

    /** The point of the stretch from start to end nearest a place. */
    private static Vector3f nearest(Vector3f place, Vector3f start, Vector3f end) {
        Vector3f along = new Vector3f(end).sub(start);
        float lengthSquared = along.lengthSquared();
        float share = lengthSquared > 0 ? Math.clamp(new Vector3f(place).sub(start).dot(along) / lengthSquared, 0F, 1F)
            : 0F;
        return along.mul(share).add(start);
    }

    private static String shader(String name) throws IOException {
        try (InputStream in = OwnBlockTest.class.getResourceAsStream("/assets/luminel/shaders/include/" + name)) {
            assertNotNull(in, name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
