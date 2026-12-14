package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;
import dev.luminel.api.TexturedQuads;
import dev.luminel.api.engine.EngineSide;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/**
 * Mods' quads as the renderer draws them: back to front, a quad's corners and texture together and in their order,
 * quads as far off in the order added, and the cap still keeping the first added.
 */
class QuadOrderTest {
    private static final int CORNER_BYTES = 24;
    private static final int QUAD_BYTES = 4 * CORNER_BYTES;
    /** Where a corner's red byte lies, after its five floats. */
    private static final int RED_AT = 20;

    private final LitFrame frame = EngineSide.newFrame(new Matrix4f(), 0, 0, 0, 0F);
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

    private QuadOrder.Ordered ordered() {
        return order.backToFront(EngineSide.corners(frame.beforeTranslucents()),
            EngineSide.textures(frame.beforeTranslucents()));
    }

    private ByteBuffer sorted() {
        return ordered().corners();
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
        assertEquals(1, tag(EngineSide.corners(frame.beforeTranslucents()), 0), "the frame keeps them as added");
    }

    @Test
    void overlayQuadsAreSortedAmongThemselves() {
        square(frame.afterTranslucents(), 2, 1);
        square(frame.beforeTranslucents(), 9, 7);
        square(frame.afterTranslucents(), 6, 2);
        square(frame.afterTranslucents(), 4, 3);
        ByteBuffer drawn = order.backToFront(EngineSide.corners(frame.afterTranslucents()),
            EngineSide.textures(frame.afterTranslucents())).corners();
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
        ByteBuffer corners = EngineSide.corners(frame.beforeTranslucents());
        List<String> textures = EngineSide.textures(frame.beforeTranslucents());
        ByteBuffer asWritten = order.backToFront(corners, textures).corners();
        ByteBuffer bigEndian = corners.duplicate().order(ByteOrder.BIG_ENDIAN);
        assertEquals(asWritten, new QuadOrder().backToFront(bigEndian, textures).corners(),
            "a view reading in another order sorts the same, byte for byte");
    }

    /** Which quad added this was, from the color {@link #quadsInAnyOrderComeOutFarthestFirst} gives it. */
    private static int added(ByteBuffer corners, int quad) {
        int at = quad * QUAD_BYTES + RED_AT;
        return (corners.get(at) & 0xFF) << 16 | (corners.get(at + 1) & 0xFF) << 8 | corners.get(at + 2) & 0xFF;
    }

    @Test
    void theCapStillKeepsTheFirstAdded() {
        for (int quad = 0; quad < LitQuads.MAX_QUADS; quad++) {
            square(frame.beforeTranslucents(), 1 + quad % 50, 1);
        }
        frame.beforeTranslucents().corner(0, -100, 0, 0xFFFF0000);
        assertFalse(frame.beforeTranslucents().corner(0, -100, 1, 0xFFFF0000), "a quad past the cap is dropped");
        ByteBuffer drawn = sorted();
        assertEquals(LitQuads.MAX_QUADS * QUAD_BYTES, drawn.remaining());
        float farthest = drawn.getFloat(Float.BYTES);
        assertEquals(-50F, farthest, "the farthest kept first, not the far one dropped");
        assertEquals(-1F, drawn.getFloat((LitQuads.MAX_QUADS - 1) * QUAD_BYTES + Float.BYTES));
        for (int corner = 0; corner < LitQuads.MAX_QUADS * 4; corner++) {
            assertEquals(1, tag(drawn, corner));
        }
    }

    @Test
    void aLoneQuadIsDrawnAsAdded() {
        square(frame.beforeTranslucents(), 1, 1);
        ByteBuffer corners = EngineSide.corners(frame.beforeTranslucents());
        QuadOrder.Ordered alone = order.backToFront(corners, EngineSide.textures(frame.beforeTranslucents()));
        assertSame(corners, alone.corners());
        assertTrue(corners.isReadOnly());
        assertEquals(Arrays.asList((String) null), alone.textures());
    }

    @Test
    void aQuadsTextureAndItsUvGoWithIt() {
        LitQuads quads = frame.beforeTranslucents();
        square(quads, 1, 1);
        TexturedQuads glow = quads.textured("mod:glow/far");
        glow.corner(0, -9, 0, 0.25F, 0.75F, 0xFF020000);
        glow.corner(0, -9, 1, 0.25F, 0.75F, 0xFF020000);
        glow.corner(1, -9, 1, 0.5F, 0.75F, 0xFF020000);
        glow.corner(1, -9, 0, 0.5F, 0.75F, 0xFF020000);
        square(quads, 5, 3);
        QuadOrder.Ordered ordered = ordered();
        ByteBuffer drawn = ordered.corners();
        assertEquals(Arrays.asList("mod:glow/far", null, null), ordered.textures(), "its texture follows the quad");
        assertEquals(List.of(2, 3, 1), List.of(tag(drawn, 0), tag(drawn, 4), tag(drawn, 8)));
        assertEquals(0.25F, drawn.getFloat(QuadOrder.UV_AT));
        assertEquals(0.75F, drawn.getFloat(QuadOrder.UV_AT + Float.BYTES));
        assertEquals(0.5F, drawn.getFloat(2 * CORNER_BYTES + QuadOrder.UV_AT));
        assertEquals(0F, drawn.getFloat(QUAD_BYTES + QuadOrder.UV_AT), "an untextured corner holds 0");
    }
}
