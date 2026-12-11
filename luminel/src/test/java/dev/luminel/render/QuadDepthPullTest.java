package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Mods' quads pulled toward the camera along their own rays, by two 24-bit depth steps up to a 32nd of a block. */
class QuadDepthPullTest {
    /** Two quads' corners from the camera, from 5 blocks off to 300, past the 32nd's distance. */
    private static final float[][] CORNERS = {{3, -1.5F, -4}, {-40, 12, -40}, {0, -2, -60}, {70, 5, -95},
        {0, 0, -300}, {-110, 30, -20}, {1, 1, -1}, {200, -60, 150}};
    private static final int CORNER_BYTES = 24;

    @Test
    void eachCornerStaysOnItsRayPulledByTwoDepthStepsUpToAThirtySecond() {
        ByteBuffer corners = corners();
        ByteBuffer pulled = new QuadDepthPull().pulled(corners, CORNERS.length / 4);
        assertEquals(CORNERS.length * CORNER_BYTES, pulled.remaining(), "every corner is handed on");
        for (int at = 0; at < CORNERS.length; at++) {
            float[] from = CORNERS[at];
            float[] to = {pulled.getFloat(at * CORNER_BYTES), pulled.getFloat(at * CORNER_BYTES + 4),
                pulled.getFloat(at * CORNER_BYTES + 8)};
            double distance = length(from);
            double cross = length(new float[] {from[1] * to[2] - from[2] * to[1], from[2] * to[0] - from[0] * to[2],
                from[0] * to[1] - from[1] * to[0]});
            assertTrue(cross <= 1e-5 * distance * length(to), "a corner stays on its ray: " + at);
            assertTrue(dot(from, to) > 0, "and on the camera's side: " + at);
            double expected = Math.min(Math.scalb(1.0, -23) / 0.05 * distance * distance, 1.0 / 32);
            assertEquals(expected, distance - length(to), 1e-6 + 4 * Math.ulp((float) distance),
                "it is pulled two 24-bit steps at its distance, up to a 32nd: " + at);
            assertEquals(at / 8F, pulled.getFloat(at * CORNER_BYTES + 12), "its u is kept: " + at);
            assertEquals(-at, pulled.getFloat(at * CORNER_BYTES + 16), "its v is kept: " + at);
            assertEquals(at, pulled.getInt(at * CORNER_BYTES + 20), "its color is kept: " + at);
        }
    }

    @Test
    void theCornersHandedInKeepTheirPlaces() {
        ByteBuffer corners = corners();
        ByteBuffer before = corners.duplicate();
        new QuadDepthPull().pulled(corners, CORNERS.length / 4);
        assertEquals(0, corners.position(), "the corners handed in are read where they start");
        assertEquals(before, corners, "and left as they were, for the sort and anything reading the frame's quads");
    }

    @Test
    void cornersHandedInThroughABigEndianViewArePulledAsWritten() {
        ByteBuffer corners = corners();
        ByteBuffer asWritten = new QuadDepthPull().pulled(corners, CORNERS.length / 4);
        ByteBuffer bigEndian = corners.duplicate().order(ByteOrder.BIG_ENDIAN);
        assertEquals(asWritten, new QuadDepthPull().pulled(bigEndian, CORNERS.length / 4),
            "a view reading in another order hands on the same corners, uv and colors, byte for byte");
    }

    @Test
    void theSortBackToFrontTakesTheCornersBeforeThePull() throws IOException {
        String lights = Files.readString(Path.of(System.getProperty("luminel.sources"))
            .resolve("main/java/dev/luminel/render/DepthLights.java"));
        int sorted = lights.indexOf("quadOrder.backToFront(corners, textures)");
        int pulled = lights.indexOf("quadPull.pulled(ordered.corners(), textures.size())");
        assertTrue(sorted >= 0 && pulled > sorted, "mods' quads are sorted by where they lie, then pulled");
    }

    private static ByteBuffer corners() {
        ByteBuffer corners = ByteBuffer.allocate(CORNERS.length * CORNER_BYTES).order(ByteOrder.nativeOrder());
        for (int at = 0; at < CORNERS.length; at++) {
            corners.putFloat(CORNERS[at][0]).putFloat(CORNERS[at][1]).putFloat(CORNERS[at][2]).putFloat(at / 8F)
                .putFloat(-at).putInt(at);
        }
        return corners.flip();
    }

    private static double length(float[] v) {
        return Math.sqrt((double) v[0] * v[0] + (double) v[1] * v[1] + (double) v[2] * v[2]);
    }

    private static double dot(float[] a, float[] b) {
        return (double) a[0] * b[0] + (double) a[1] * b[1] + (double) a[2] * b[2];
    }
}
