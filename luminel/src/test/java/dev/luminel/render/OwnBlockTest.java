package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * Whether a light standing in lies in the block of a pixel's surface, as luminel:game_light.glsl asks it
 * (luminelInOwnBlock), mirrored: on every face of a consumer's strips' blocks, joints and ends too, and on none of the
 * floor or wall they lie on, seen from near and far, askew, through the depth's error, and by a block's edge with the
 * next face's normal.
 */
class OwnBlockTest {
    /** How far inside a block a light must lie to be in it, and how far a pixel steps to find its block, in blocks. */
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
    /** How far off a block's face a stretch must pass for the reference to be sure which side, in blocks. */
    private static final double SURE = 1e-4;
    private static final Vector3f UP = new Vector3f(0, 1, 0);
    private static final Vector3f EAST = new Vector3f(1, 0, 0);
    private static final Vector3f SOUTH = new Vector3f(0, 0, 1);

    @Test
    void theShaderAsksAsHere() throws IOException {
        String gameLight = shader("game_light.glsl");
        for (String held : new String[] {"const float LUMINEL_IN_BLOCK = 1.0 / 64.0;",
            "const float LUMINEL_FACE_BLOCK_STEP = 1.0 / 16.0;", "const float LUMINEL_FACE_BLOCK_ON_STEPS = 32.0;",
            "const float LUMINEL_FACE_BLOCK_ON_MOST = 1.0 / 64.0;",
            "const float LUMINEL_DEPTH_STEP_ALONG = 2.0 * LUMINEL_DEPTH_TILT;",
            "const float LUMINEL_SURFACE_BLOCK_STEP = 1.0 / 32.0;", "    float far = length(position);",
            "    float on = min(LUMINEL_FACE_BLOCK_ON_STEPS * LUMINEL_DEPTH_STEP_ALONG * far * far, "
                + "LUMINEL_FACE_BLOCK_ON_MOST);",
            "    vec3 stepped = mat3(viewToWorld) * (position * (on / far) - normal * behind);",
            "    vec3 middle = fromBlock + (toStart + toEnd) * 0.5 - 0.5;",
            "    vec3 halfway = (toEnd - toStart) * 0.5;", "    vec3 spread = abs(halfway);",
            "    float inner = 0.5 - LUMINEL_IN_BLOCK;", "    return all(lessThanEqual(abs(middle), inner + spread))",
            "        && all(lessThanEqual(abs(cross(middle, halfway)), inner * (spread.yzx + spread.zxy)));",
            "    return luminelInFaceBlock(fromBlock, toStart, toEnd)",
            "        || behind && luminelInFaceBlock(fromThinBlock, toStart, toEnd);"}) {
            assertTrue(gameLight.contains(held), "game_light.glsl holds: " + held);
        }
        assertTrue(shader("lighting.glsl").contains("const float LUMINEL_DEPTH_TILT = 5.96e-8 / 0.1;"),
            "a depth's step tilts a normal by half of what it moves a surface along the view ray");
        String depthLights = shader("depth_lights.glsl");
        for (String held : new String[] {"    mat3 toWorld = mat3(viewToWorld);",
            "        LUMINEL_FACE_BLOCK_STEP), luminelFromFaceBlock(",
            "        LUMINEL_SURFACE_BLOCK_STEP), toWorld * (Lights[light * 4].xyz - lit.position),",
            "        toWorld * (Lights[light * 4 + 1].xyz - lit.position), dot(toNearest(light, lit), lit.normal)",
            "dot(toNearest(light, lit), lit.normal) < 0.0);"}) {
            assertTrue(depthLights.contains(held), "depth_lights.glsl holds: " + held);
        }
    }

    @Test
    void aStretchIsInABlockWhereverItPassesInsideIt() {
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
    }

    /**
     * Lights standing in and the faces seen round them, each a line of pixels with its normal and whether it lies on a
     * light's own block: every pixel along it seen from each distance straight on and askew from each side, its depth
     * off by the depth's error either way, but those within a pixel and that error of a face whose answer differs,
     * where the step on along the view ray may take a pixel for that face's block.
     */
    private static final class Shape {
        private final List<Stretch> lights;
        private final List<String> wrong = new ArrayList<>();
        private int seen;

        Shape(List<Stretch> lights) {
            this.lights = lights;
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
                if (ownBlock(new Vector3f(place).add(off), facing, straight, 0) != own
                    || ownBlock(new Vector3f(place).sub(off), facing, straight, 0) != own) {
                    return true;
                }
            }
            return false;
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
            }
        }

        void assertSeen() {
            assertTrue(wrong.isEmpty(), wrong.size() + " of " + seen + " pixels wrong, as " + wrong.subList(0,
                Math.min(5, wrong.size())));
        }

        /**
         * Whether a light lies in the block of a pixel's surface, as inLightsBlock asks for each light near enough, the
         * pixel seen from so far off (0 for no step on along the ray).
         */
        private boolean ownBlock(Vector3f place, Vector3f normal, Vector3f ray, float far) {
            for (Stretch light : lights) {
                Vector3f nearest = nearest(place, light.start(), light.end());
                if (nearest.distance(place) < LightBlocks.IN_BLOCK && inOwnBlock(fromBlock(place, normal, ray, far,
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
