package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/**
 * Mods' quads as the renderer draws them: back to front, a quad's corners together and in their order, quads as far off
 * in the order added, and the cap still keeping the first added.
 */
class QuadOrderTest {
    private static final int CORNER_BYTES = 16;
    private static final int QUAD_BYTES = 4 * CORNER_BYTES;
    /** Where a corner's red byte lies, after its three floats. */
    private static final int RED_AT = 12;

    private final LitFrame frame = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
    private final QuadOrder order = new QuadOrder();

    /** A square a block wide facing up, {@code down} blocks under the camera, its corners' red its tag. */
    private static void square(LitQuads quads, double down, int tag) {
        int argb = 0xFF000000 | tag << 16;
        quads.corner(-0.5, -down, -0.5, argb);
        quads.corner(-0.5, -down, 0.5, argb);
        quads.corner(0.5, -down, 0.5, argb);
        quads.corner(0.5, -down, -0.5, argb);
    }

    private static int tag(ByteBuffer corners, int corner) {
        return corners.get(corner * CORNER_BYTES + RED_AT) & 0xFF;
    }

    private ByteBuffer sorted() {
        return order.backToFront(frame.beforeTranslucents().corners(), frame.beforeTranslucents().size());
    }

    @Test
    void twoOverlappingQuadsAddedNearFirstAreDrawnFarFirst() {
        square(frame.beforeTranslucents(), 1, 1);
        square(frame.beforeTranslucents(), 5, 2);
        ByteBuffer drawn = sorted();
        assertEquals(2 * QUAD_BYTES, drawn.remaining());
        assertEquals(ByteOrder.nativeOrder(), drawn.order());
        assertEquals(2, tag(drawn, 0), "the farther first");
        assertEquals(-5F, drawn.getFloat(Float.BYTES));
        assertEquals(1, tag(drawn, 4), "the nearer over it");
        assertEquals(1, tag(frame.beforeTranslucents().corners(), 0), "the frame keeps them as added");
    }

    @Test
    void overlayQuadsAreSortedAmongThemselves() {
        square(frame.afterTranslucents(), 2, 1);
        square(frame.beforeTranslucents(), 9, 7);
        square(frame.afterTranslucents(), 6, 2);
        square(frame.afterTranslucents(), 4, 3);
        ByteBuffer overlay = frame.afterTranslucents().corners();
        ByteBuffer drawn = order.backToFront(overlay, overlay.remaining() / QUAD_BYTES);
        assertEquals(3 * QUAD_BYTES, drawn.remaining());
        assertEquals(2, tag(drawn, 0), "the farthest first");
        assertEquals(3, tag(drawn, 4));
        assertEquals(1, tag(drawn, 8), "the nearest last, none of those before translucents among them");
    }

    @Test
    void aMixedBatchStaysGroupedByQuad() {
        int[] downs = {3, 9, 1, 6, 4};
        for (int quad = 0; quad < downs.length; quad++) {
            LitQuads quads = quad % 2 == 0 ? frame.beforeTranslucents() : frame.additiveBeforeTranslucents();
            quads.corner(0, -downs[quad], 0, 0xFF000000 | quad << 16);
            quads.corner(0, -downs[quad], 2 * downs[quad], 0xFF000000 | quad << 16 | 1 << 8);
            quads.corner(1, -downs[quad], 0, 0xFF000000 | quad << 16 | 2 << 8);
            quads.corner(1, 0, 0, 0xFF000000 | quad << 16 | 3 << 8);
        }
        ByteBuffer drawn = sorted();
        int[] expected = {1, 3, 4, 0, 2};
        for (int at = 0; at < expected.length; at++) {
            for (int corner = 0; corner < 4; corner++) {
                int from = (at * 4 + corner) * CORNER_BYTES;
                assertEquals(expected[at], drawn.get(from + RED_AT) & 0xFF, "quad " + at + " corner " + corner);
                assertEquals(corner, drawn.get(from + RED_AT + 1) & 0xFF, "its corners in their order");
                assertEquals(expected[at] % 2 == 0 ? 0xFF : 0, drawn.get(from + RED_AT + 3) & 0xFF, "its blend kept");
            }
        }
    }

    @Test
    void quadsAsFarOffKeepTheOrderAdded() {
        for (int tag = 0; tag < 5; tag++) {
            square(frame.beforeTranslucents(), 2, tag);
        }
        ByteBuffer drawn = sorted();
        for (int tag = 0; tag < 5; tag++) {
            assertEquals(tag, tag(drawn, tag * 4));
        }
    }

    @Test
    void quadsInAnyOrderComeOutFarthestFirst() {
        Random random = new Random(7);
        int count = 3000;
        for (int quad = 0; quad < count; quad++) {
            double down = random.nextInt(4) == 0 ? 20 : Math.exp(random.nextDouble() * 12 - 4);
            int argb = 0xFF000000 | quad;
            for (int corner = 0; corner < 4; corner++) {
                frame.beforeTranslucents().corner(corner % 2 - 0.5, -down, corner / 2 - 0.5, argb);
            }
        }
        ByteBuffer drawn = sorted();
        for (int at = 1; at < count; at++) {
            float before = drawn.getFloat((at - 1) * QUAD_BYTES + Float.BYTES);
            float now = drawn.getFloat(at * QUAD_BYTES + Float.BYTES);
            assertTrue(now >= before, "farther first at " + at);
            if (now == before) {
                assertTrue(added(drawn, at) > added(drawn, at - 1), "as far off in the order added at " + at);
            }
        }
    }

    @Test
    void cornersHandedInThroughABigEndianViewSortTheSame() {
        Random random = new Random(11);
        for (int quad = 0; quad < 200; quad++) {
            double down = Math.exp(random.nextDouble() * 8 - 2);
            for (int corner = 0; corner < 4; corner++) {
                frame.beforeTranslucents().corner(corner % 2 - 0.5, -down, corner / 2 - 0.5, 0xFF000000 | quad);
            }
        }
        ByteBuffer corners = frame.beforeTranslucents().corners();
        ByteBuffer asWritten = order.backToFront(corners, frame.beforeTranslucents().size());
        ByteBuffer bigEndian = corners.duplicate().order(ByteOrder.BIG_ENDIAN);
        assertEquals(asWritten, new QuadOrder().backToFront(bigEndian, frame.beforeTranslucents().size()),
            "a view reading in another order sorts the same, byte for byte");
    }

    /** Which quad added this was, from the colour {@link #quadsInAnyOrderComeOutFarthestFirst} gives it. */
    private static int added(ByteBuffer corners, int quad) {
        int at = quad * QUAD_BYTES + RED_AT;
        return (corners.get(at) & 0xFF) << 16 | (corners.get(at + 1) & 0xFF) << 8 | corners.get(at + 2) & 0xFF;
    }

    @Test
    void theCapStillKeepsTheFirstAdded() {
        for (int quad = 0; quad < LitQuads.max(); quad++) {
            square(frame.beforeTranslucents(), 1 + quad % 50, 1);
        }
        frame.beforeTranslucents().corner(0, -100, 0, 0xFFFF0000);
        assertFalse(frame.beforeTranslucents().corner(0, -100, 1, 0xFFFF0000), "a quad past the cap is dropped");
        ByteBuffer drawn = sorted();
        assertEquals(LitQuads.max() * QUAD_BYTES, drawn.remaining());
        float farthest = drawn.getFloat(Float.BYTES);
        assertEquals(-50F, farthest, "the farthest kept first, not the far one dropped");
        assertEquals(-1F, drawn.getFloat((LitQuads.max() - 1) * QUAD_BYTES + Float.BYTES));
        for (int corner = 0; corner < LitQuads.max() * 4; corner++) {
            assertEquals(1, tag(drawn, corner));
        }
    }

    @Test
    void aLoneQuadIsDrawnAsAdded() {
        square(frame.beforeTranslucents(), 1, 1);
        ByteBuffer corners = frame.beforeTranslucents().corners();
        assertSame(corners, order.backToFront(corners, 1));
        assertTrue(corners.isReadOnly());
    }
}
