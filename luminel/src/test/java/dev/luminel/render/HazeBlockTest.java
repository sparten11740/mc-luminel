package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/**
 * The block the lights' beams in the air are drawn by: a beam for each light with a cone and a haze, by its place in
 * the lights' block, the rectangle over them all, and a strength that shows every cone's beam alike.
 */
class HazeBlockTest {
    private static final float CLOSE = 1e-5F;
    /** Where the quads start, in bytes, the two holding every beam and the first beam's, and how long each is. */
    private static final int DEPTHS = 32;
    private static final int PICTURE = 64;
    private static final int FIRST = 96;
    private static final int QUAD = 32;
    /** Where a quad says how far off it is set up, its light's place, and whether it lies on the screen. */
    private static final int OFF = 16;
    private static final int LIGHT = 20;
    private static final int ON_SCREEN = 28;
    /** Where a light behind colored glass lies, 30 blocks ahead. */
    private static final double BEHIND_GLASS = -30;
    /** The reach of a light whose shadows find no room. */
    private static final float NO_ROOM = 31;
    private static final String HAZE = "/assets/luminel/shaders/include/haze.glsl";

    private final LightBlocks blocks = new LightBlocks();
    private final TiledLights tiled = new TiledLights();
    private final ByteBuffer block = ByteBuffer.allocateDirect(HazeBlock.BYTES).order(ByteOrder.nativeOrder());

    /** The camera looks along negative z; a light lies so far ahead of it and to its side. */
    private static TestSpot spot(double x, double ahead, double inner, double outer) {
        return new TestSpot(x, 0, -ahead, 1, 0, 0, 8, (float) Math.toRadians(inner), (float) Math.toRadians(outer),
            0.5F);
    }

    private static TestSpot point(double x, double ahead) {
        return new TestSpot(x, 0, -ahead, 0, 0, 0, 8, DrawnLight.OPEN_CONE, DrawnLight.OPEN_CONE, 0F);
    }

    private HazeBlock.Beams write(List<TestSpot> lights, int width, int height, int spacing) {
        return new HazeBlock(light -> light.z1() == BEHIND_GLASS, light -> light.reach() == NO_ROOM).write(block,
            blocks, lights, written(blocks, tiled, lights), tiled.roundCamera(), Vec3.ZERO, new Matrix4f(),
            new HazeBlock.Screen(width, height, false), spacing);
    }

    /** Has the lights written as for a frame seen from the origin along negative z: how many are. */
    static int written(LightBlocks blocks, TiledLights tiled, List<TestSpot> lights) {
        return blocks.writeLights(ByteBuffer.allocateDirect(LightBlocks.LIGHTS_BYTES),
            ByteBuffer.allocateDirect(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), new Matrix4f(),
            Vec3.ZERO, lights, LightBlocks.Ends.AS_SET, light -> 0, light -> -1, LightBlocks.Sources.NONE, tiled,
            new ScreenBounds());
    }

    @Test
    void aBeamFadesFarOff() {
        TestSpot lamp = spot(0, 0, 10, 15);
        double[][] settled = {{39, 0.5}, {44, 0.25}, {48, 0}, {60, 0}};
        for (double[] row : settled) {
            assertEquals(row[1], HazeBlock.shown(lamp, new Vec3(0, 0, row[0])), CLOSE, row[0] + " blocks off");
        }
    }

    @Test
    void eachSpotLightHasABeamByItsPlaceInTheLightsBlock() {
        TestSpot far = spot(6, 40, 20, 30);
        TestSpot near = spot(-6, 20, 10, 15);
        assertEquals(new HazeBlock.Beams(2, 0), write(List.of(far, point(0, 30), near), 1920, 1080, 4));
        assertEquals(FIRST + 2 * QUAD, block.remaining());
        assertEquals(0F, block.getFloat(FIRST + LIGHT), "the nearest, written first");
        assertEquals(2F, block.getFloat(FIRST + QUAD + LIGHT), "the farthest, past the point light");
        assertEquals(0.5F, block.getFloat(FIRST + LIGHT + 4), CLOSE, "its haze");
        for (int all : new int[] {DEPTHS, PICTURE}) {
            assertEquals(block.getFloat(FIRST), block.getFloat(all), CLOSE, "the least of both, the nearest's");
            assertEquals(Math.max(block.getFloat(FIRST + 12), block.getFloat(FIRST + QUAD + 12)),
                block.getFloat(all + 12), CLOSE);
            assertEquals(block.getFloat(FIRST + QUAD + OFF), block.getFloat(all + OFF), CLOSE, "the farthest's");
        }
        assertEquals(List.of(0F, 1F, 0F), List.of(block.getFloat(DEPTHS + ON_SCREEN),
            block.getFloat(PICTURE + ON_SCREEN), block.getFloat(FIRST + ON_SCREEN)), "the picture's on the screen");
        assertTrue(block.getFloat(16) > 12 && block.getFloat(16) < 20, "how near the nearest reaches");
        assertEquals(block.getFloat(DEPTHS + OFF), block.getFloat(20), CLOSE, "and how far the farthest");
    }

    @Test
    void aLightWithoutRoomForItsShadowsHasNoBeam() {
        TestSpot passing = new TestSpot(0, 0, -20, 1, 0, 0, NO_ROOM, 0.2F, 0.4F, 0.5F);
        assertEquals(1, write(List.of(passing, spot(-6, 30, 10, 15)), 1920, 1080, 4).count());
    }

    @Test
    void theBeamsThroughColoredGlassComeLast() {
        assertEquals(new HazeBlock.Beams(2, 1),
            write(List.of(spot(6, 40, 20, 30), spot(-6, 20, 10, 15), spot(0, 30, 10, 15)), 1920, 1080, 4));
        assertEquals(List.of(0F, 2F, 1F), List.of(block.getFloat(FIRST + LIGHT), block.getFloat(FIRST + QUAD + LIGHT),
            block.getFloat(FIRST + 2 * QUAD + LIGHT)), "the light written second");
    }

    /** The richer shader draws a beam from a lens, told its radius in the fraction of the light's place. */
    @Test
    void aLensIsToldWithTheLightsPlace() throws IOException {
        TestSpot lamp = new TestSpot(6, 0, -40, 1, 0, 0, 8, 0.2F, 0.4F, 0.5F, 0.3125F, 1F);
        assertEquals(new HazeBlock.Beams(1, 1), write(List.of(lamp, spot(-6, 20, 10, 15)), 1920, 1080, 4));
        assertEquals(HazeBlock.told(1, 0.3125F), block.getFloat(FIRST + QUAD + LIGHT));
        assertTrue(ShaderDeclarations.resource(HAZE).contains("LENS_PART = 8.0;"));
        for (int index = 0; index < LightBlocks.MAX_LIGHTS; index++) {
            for (float lens = 0; lens <= 2; lens += 0.01F) {
                float told = HazeBlock.told(index, lens);
                assertEquals(index, (int) told, "the light's place, the fraction dropped");
                assertEquals(lens, (told - index) * 8, 1e-4F, "the lens");
            }
        }
    }

    @Test
    void aBeamRoundTheCameraTakesTheWholeScreen() {
        assertEquals(2, write(List.of(spot(0, 40, 20, 30), spot(-1, 0.2, 20, 30)), 1920, 1080, 1).count());
        assertEquals(0F, block.getFloat(DEPTHS + OFF), "the rectangle over them all");
        assertEquals(0F, block.getFloat(FIRST + OFF), "the light round the camera, first");
        assertTrue(block.getFloat(FIRST + QUAD + OFF) > 0, "the other keeps its own");
        assertEquals(0, write(List.of(point(0, 2)), 1920, 1080, 1).count(), "no light with a cone");
    }

    @Test
    void theTargetsLastTexelsReachPastTheScreen() {
        write(List.of(spot(0, 20, 20, 30)), 1918, 1080, 4);
        assertEquals(4F, block.getFloat(0));
        assertEquals(1918F / 1920, block.getFloat(4), CLOSE);
        assertEquals(1F, block.getFloat(8), CLOSE);
    }

    /** The shader's strength against what a view square across the beam adds up five blocks out. */
    @Test
    void everyConesBeamShowsAboutTheWholeColorFiveBlocksOut() throws IOException {
        String shader = ShaderDeclarations.resource(HAZE);
        assertTrue(shader.contains("float rim = 0.5 * (Lights[light * 4 + 1].w + Lights[light * 4 + 3].w);\n"));
        assertTrue(shader.contains("strength *= 4.5 / sqrt(max(1.0 - rim * rim, 3e-4));\n"));
        assertTrue(shader.contains("ALONG_LESS = 0.5;") && shader.contains("ALONG_NONE = 0.9;"), "as summed here");
        for (double[] cone : new double[][] {{0, 42}, {24, 42}, {42, 42}, {60, 80}, {0, 90}, {12, 25}, {1, 2}}) {
            double rim = (Math.cos(Math.toRadians(cone[0])) + Math.cos(Math.toRadians(cone[1]))) / 2;
            double strength = 4.5 / Math.sqrt(Math.max(1 - rim * rim, 3e-4));
            assertEquals(1, strength * acrossTheBeam(cone, 5) * LightBlocks.BRIGHTNESS, 0.06,
                "a cone of " + cone[0] + " to " + cone[1]);
        }
    }

    /** What the haze scatters to an eye looking square across a beam so far from its lamp, summed finely. */
    private static double acrossTheBeam(double[] cone, double out) {
        double sum = 0;
        double step = 1e-3;
        double inner = Math.cos(Math.toRadians(cone[0]));
        double outer = Math.cos(Math.toRadians(cone[1]));
        for (double along = -32 + step / 2; along < 32; along += step) {
            double away = Math.hypot(out, along);
            double window = Math.max(1 - away * away / 1024, 0);
            sum += smoothstep(outer, Math.max(inner, outer + 1e-4), out / away) * window * window
                * (1 - smoothstep(0.5, 0.9, along / away)) / (away * away + 1) * step;
        }
        return sum;
    }

    private static double smoothstep(double from, double to, double at) {
        double share = Math.min(Math.max((at - from) / (to - from), 0), 1);
        return share * share * (3 - 2 * share);
    }
}
