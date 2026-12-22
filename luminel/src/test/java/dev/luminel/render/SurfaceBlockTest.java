package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector3i;
import org.junit.jupiter.api.Test;

/**
 * The block a pixel takes its own color from, found as luminel:game_light.glsl's luminelBlockColor finds it, in the
 * shader's floats: a floor's by a wall's foot the floor's, never the one under the wall, and at a block's edge with the
 * next face's normal the block's still, from half a block off to where the grid ends, through the depth's error.
 */
class SurfaceBlockTest {
    private static final float STEP = 1 / 32F;
    private static final float ON_STEPS = 32;
    private static final float ON_MOST = 1 / 64F;
    /** How far a step of a 24-bit depth lies along the view ray, per block of distance squared. */
    private static final float DEPTH_STEP = 5.96e-8F / 0.05F;
    /** How many steps a pixel's depth may lie off its plane, either way. */
    private static final float DEPTH_ERROR_STEPS = 5;
    private static final float[] SEEN_FROM = {0.5F, 1, 1.5F, 2, 6, 10, 20, 40, 47};
    /** A pixel's width per block of distance, at the game's 70-degree view on 1080 rows. */
    private static final float PIXEL = 2 * (float) Math.tan(Math.toRadians(35)) / 1080;
    private static final int GRID = GameLightGrid.WINDOW_BLOCKS;
    private static final int TRIES = 4000;
    private static final Vector3i NONE = null;

    @Test
    void aFloorByAWallsFootTakesTheFloorsColorNotThatUnderTheWall() {
        Random random = new Random(3);
        for (float far : SEEN_FROM) {
            for (int at = 0; at < TRIES; at++) {
                Vector3i floor = anywhere(random);
                Vector3i underWall = new Vector3i(floor).add(0, 0, -1);
                // Down and on to the wall north of the floor's block, its pixel a quarter of one's width off it.
                Vector3d ray = new Vector3d(random.nextDouble(-1, 1), -random.nextDouble(0.15, 1),
                    -random.nextDouble(0.1, 1)).normalize();
                Vector3d place = new Vector3d(floor.x + 0.5, floor.y + 1, floor.z + PIXEL * far / 4);
                assertEquals(floor, found(place, ray, far, error(random, far), new Vector3f(0, 1, 0),
                    List.of(floor, underWall)), far + " blocks off along " + ray);
            }
        }
    }

    @Test
    void aBlocksEdgeWithTheNextFacesNormalTakesTheBlocksColor() {
        Random random = new Random(5);
        for (float far : SEEN_FROM) {
            for (int at = 0; at < TRIES; at++) {
                Vector3i block = anywhere(random);
                int shown = random.nextInt(3);
                int next = (shown + 1 + random.nextInt(2)) % 3;
                int[] sides = {random.nextInt(2), random.nextInt(2), random.nextInt(2)};
                // Seen so that both faces of the edge show, their normals towards the camera.
                Vector3d ray = new Vector3d(random.nextDouble(-1, 1), random.nextDouble(-1, 1),
                    random.nextDouble(-1, 1));
                ray.setComponent(shown, (sides[shown] == 1 ? -1 : 1) * random.nextDouble(0.3, 1));
                ray.setComponent(next, (sides[next] == 1 ? -1 : 1) * random.nextDouble(0.3, 1));
                ray.normalize();
                Vector3d place = new Vector3d(block.x + 0.5, block.y + 0.5, block.z + 0.5);
                place.setComponent(shown, block.get(shown) + sides[shown]);
                place.setComponent(next, block.get(next) + sides[next]);
                Vector3f normal = new Vector3f();
                normal.setComponent(next, sides[next] == 1 ? 1 : -1);
                assertEquals(block, found(place, ray, far, error(random, far), normal, List.of(block)),
                    far + " blocks off along " + ray + ", facing " + normal);
            }
        }
    }

    @Test
    void theShaderFindsItSo() throws IOException {
        String shader;
        try (InputStream in = getClass().getResourceAsStream("/assets/luminel/shaders/include/game_light.glsl")) {
            shader = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        for (String held : List.of("const float LUMINEL_SURFACE_BLOCK_STEP = 1.0 / 32.0;",
            "    ivec3 texel = luminelGameLightPlace(ivec3(floor(place)) + ivec3(cameraInGrid));",
            "    vec3 behind = luminelGridPlace(position - normal * LUMINEL_SURFACE_BLOCK_STEP, viewToWorld, "
                + "cameraFraction);\n    int entry = luminelSurfaceEntry(behind, cameraInGrid);\n",
            "    if (entry == 0) {\n        entry = luminelSurfaceEntry(behind + mat3(viewToWorld) * "
                + "luminelStepOn(position), cameraInGrid);\n    }\n")) {
            assertTrue(shader.contains(held), "game_light.glsl holds: " + held);
        }
    }

    /** A block some way from the world's middle, where its place in the grid is any. */
    private static Vector3i anywhere(Random random) {
        return new Vector3i(random.nextInt(-3000, 3000), random.nextInt(-60, 300), random.nextInt(-3000, 3000));
    }

    /** How far off its plane a pixel's depth puts it along the view ray, in blocks. */
    private static double error(Random random, float far) {
        return random.nextDouble(-1, 1) * DEPTH_ERROR_STEPS * DEPTH_STEP * far * far;
    }

    /** The block of those colored that a pixel at a place takes, seen along a ray from so far off; NONE for none. */
    private static Vector3i found(Vector3d place, Vector3d ray, float far, double error, Vector3f normal,
        List<Vector3i> colored) {
        Vector3d camera = new Vector3d(ray).mul(-far).add(place);
        Vector3f fraction = new Vector3f((float) (camera.x - Math.floor(camera.x)),
            (float) (camera.y - Math.floor(camera.y)), (float) (camera.z - Math.floor(camera.z)));
        int[] inGrid = {Math.floorMod((int) Math.floor(camera.x), GRID),
            Math.floorMod((int) Math.floor(camera.y), GRID),
            Math.floorMod((int) Math.floor(camera.z), GRID)};
        Vector3f position = new Vector3d(ray).mul(far + error).get(new Vector3f());
        Vector3f behind = new Vector3f(normal).mul(-STEP).add(position).add(fraction);
        Vector3i entry = entryAt(behind, inGrid, colored);
        if (entry != NONE) {
            return entry;
        }
        float length = position.length();
        float on = Math.min(ON_STEPS * DEPTH_STEP * length * length, ON_MOST);
        return entryAt(new Vector3f(position).mul(on / length).add(behind), inGrid, colored);
    }

    /** luminelSurfaceEntry: the colored block whose place in the grid a place from the camera's block falls on. */
    private static Vector3i entryAt(Vector3f place, int[] inGrid, List<Vector3i> colored) {
        List<Integer> texel = new ArrayList<>();
        for (int axis = 0; axis < 3; axis++) {
            texel.add((int) Math.floor(place.get(axis)) + inGrid[axis] & GRID - 1);
        }
        return colored.stream().filter(block -> texel.equals(List.of(block.x & GRID - 1, block.y & GRID - 1,
            block.z & GRID - 1))).findFirst().orElse(NONE);
    }
}
