package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicReference;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/**
 * A frame's quads as a mod adds them and Luminel reads them: corners from the camera, colours times their alpha, one
 * count for both views, a quad left short dropped as its mod's call ends, the cap, and who may add when.
 */
class LitQuadsTest {
    private static final int CORNER_BYTES = 16;
    private static final int QUAD_BYTES = 4 * CORNER_BYTES;

    private final LitFrame frame = new LitFrame(new Matrix4f(), 100, 64, -20, 0F);

    private static void quad(LitQuads quads, double x, int argb) {
        quads.corner(x, 64, -20, argb);
        quads.corner(x, 64, -19, argb);
        quads.corner(x + 1, 64, -19, argb);
        quads.corner(x + 1, 64, -20, argb);
    }

    private static int[] colour(ByteBuffer corners, int corner) {
        int at = corner * CORNER_BYTES + 12;
        return new int[] {corners.get(at) & 0xFF, corners.get(at + 1) & 0xFF, corners.get(at + 2) & 0xFF,
            corners.get(at + 3) & 0xFF};
    }

    @Test
    void aCornerLiesFromTheCameraInTheMachinesByteOrder() {
        frame.quads().corner(101.5, 64.25, -22, 0xFFFFFFFF);
        quad(frame.quads(), 103, 0xFFFFFFFF);
        ByteBuffer corners = frame.quads().corners();
        assertEquals(ByteOrder.nativeOrder(), corners.order());
        assertTrue(corners.isReadOnly());
        assertEquals(1.5F, corners.getFloat(0));
        assertEquals(0.25F, corners.getFloat(4));
        assertEquals(-2F, corners.getFloat(8));
    }

    @Test
    void aPlaceFarFromTheOriginKeepsItsPrecision() {
        LitFrame far = new LitFrame(new Matrix4f(), 20_000_000, 64, 0, 0F);
        quad(far.quads(), 20_000_000.125, 0xFFFFFFFF);
        assertEquals(0.125F, far.quads().corners().getFloat(0));
    }

    @Test
    void aColourIsStoredTimesItsAlpha() {
        quad(frame.quads(), 100, 0x80FF4000);
        assertEquals(1, frame.quads().size());
        int[] stored = colour(frame.quads().corners(), 0);
        assertEquals(128, stored[0]);
        assertEquals(32, stored[1]);
        assertEquals(0, stored[2]);
        assertEquals(128, stored[3]);
    }

    @Test
    void anAddedQuadKeepsItsStrengthAndHidesNothing() {
        quad(frame.additiveQuads(), 100, 0x80FF4000);
        int[] stored = colour(frame.additiveQuads().corners(), 0);
        assertEquals(128, stored[0]);
        assertEquals(32, stored[1]);
        assertEquals(0, stored[3]);
    }

    @Test
    void bothViewsShareOneCountAndAQuadMayMixThem() {
        quad(frame.quads(), 100, 0xFFFFFFFF);
        frame.additiveQuads().corner(102, 64, -20, 0xFFFFFFFF);
        frame.quads().corner(102, 64, -19, 0xFFFFFFFF);
        frame.additiveQuads().corner(103, 64, -19, 0xFFFFFFFF);
        assertEquals(1, frame.additiveQuads().size(), "three corners are no quad yet");
        frame.quads().corner(103, 64, -20, 0xFFFFFFFF);
        assertEquals(2, frame.quads().size());
        assertEquals(2, frame.additiveQuads().size());
        ByteBuffer corners = frame.quads().corners();
        assertEquals(2 * QUAD_BYTES, corners.remaining());
        assertEquals(0, colour(corners, 4)[3]);
        assertEquals(255, colour(corners, 5)[3]);
    }

    @Test
    void aQuadLeftShortIsNotAmongTheCorners() {
        quad(frame.quads(), 100, 0xFFFFFFFF);
        frame.quads().corner(102, 64, -20, 0xFFFFFFFF);
        assertEquals(1, frame.quads().size());
        assertEquals(QUAD_BYTES, frame.quads().corners().remaining());
    }

    @Test
    void aQuadACallLeavesShortIsDroppedAndTheNextCallStartsAfresh() {
        frame.call(called -> {
            quad(called.quads(), 100, 0xFFFF0000);
            called.quads().corner(102, 64, -20, 0xFFFF0000);
            called.quads().corner(102, 64, -19, 0xFFFF0000);
        });
        frame.call(called -> quad(called.quads(), 110, 0xFF0000FF));
        assertEquals(2, frame.quads().size());
        ByteBuffer corners = frame.quads().corners();
        assertEquals(10F, corners.getFloat(QUAD_BYTES), "the second mod's first corner starts its own quad");
        assertEquals(255, colour(corners, 4)[2]);
        assertEquals(0, colour(corners, 7)[0]);
    }

    @Test
    void aQuadLeftShortByACallThatThrowsIsDroppedToo() {
        assertThrows(IllegalStateException.class, () -> frame.call(called -> {
            called.quads().corner(102, 64, -20, 0xFFFF0000);
            throw new IllegalStateException("a mod's mistake");
        }));
        frame.call(called -> quad(called.quads(), 110, 0xFF0000FF));
        assertEquals(1, frame.quads().size());
        assertEquals(10F, frame.quads().corners().getFloat(0));
    }

    @Test
    void pastTheMostAFrameDrawsAQuadIsDroppedWhole() {
        LitQuads quads = frame.quads();
        for (int at = 0; at < LitQuads.max(); at++) {
            quad(quads, 100, 0xFFFFFFFF);
        }
        assertEquals(8192, LitQuads.max());
        assertEquals(LitQuads.max(), quads.size());
        for (int corner = 0; corner < 4; corner++) {
            assertFalse(frame.additiveQuads().corner(100, 64, -20, 0xFFFFFFFF));
        }
        assertEquals(LitQuads.max(), quads.size());
        assertEquals(LitQuads.max() * QUAD_BYTES, quads.corners().remaining());
    }

    @Test
    void aCornerIsTakenUntilTheFrameIsFull() {
        assertTrue(frame.quads().corner(100, 64, -20, 0xFFFFFFFF));
    }

    @Test
    void onceItsCallHasReturnedAFrameTakesNoMoreQuads() {
        AtomicReference<LitQuads> kept = new AtomicReference<>();
        frame.call(called -> kept.set(called.quads()));
        assertThrows(IllegalStateException.class, () -> kept.get().corner(100, 64, -20, 0xFFFFFFFF));
        assertEquals(0, kept.get().size());
    }

    @Test
    void anotherThreadAddsNoQuads() throws InterruptedException {
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread other = new Thread(() -> frame.quads().corner(100, 64, -20, 0xFFFFFFFF));
        other.setUncaughtExceptionHandler((thread, failure) -> thrown.set(failure));
        other.start();
        other.join();
        assertTrue(thrown.get() instanceof IllegalStateException);
    }

    @Test
    void aCornerNowhereIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> frame.quads().corner(Double.NaN, 64, -20, 0xFFFFFFFF));
        assertThrows(IllegalArgumentException.class,
            () -> frame.quads().corner(100, Double.POSITIVE_INFINITY, -20, 0xFFFFFFFF));
    }

    @Test
    void aFrameWithoutQuadsHoldsNoCorners() {
        assertEquals(0, frame.quads().size());
        assertEquals(0, frame.quads().corners().remaining());
    }
}
