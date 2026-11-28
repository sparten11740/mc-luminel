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
 * A frame's quads as a mod adds them and Luminel reads them: corners from the camera, given in the world or from it,
 * colours times their alpha, one count for both views, the overlay quads apart under the same cap, a quad left short
 * dropped as its mod's call ends, every quad of a call that throws dropped, the cap and the room left under it, and who
 * may add when.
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

    /** The same quad as {@link #quad}, given from the frame's camera at 100, 64, -20. */
    private static void quadFromCamera(LitQuads quads, float dx, int argb) {
        quads.cornerFromCamera(dx, 0, 0, argb);
        quads.cornerFromCamera(dx, 0, 1, argb);
        quads.cornerFromCamera(dx + 1, 0, 1, argb);
        quads.cornerFromCamera(dx + 1, 0, 0, argb);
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
    void aCornerFromTheCameraIsStoredAsTheSamePlaceInTheWorldIs() {
        LitFrame inWorld = new LitFrame(new Matrix4f(), 100, 64, -20, 0F);
        quad(inWorld.quads(), 101.5, 0x80FF4000);
        quad(inWorld.additiveQuads(), 103, 0x80FF4000);
        quad(inWorld.overlayQuads(), 105, 0x800000FF);
        quadFromCamera(frame.quads(), 1.5F, 0x80FF4000);
        quadFromCamera(frame.additiveQuads(), 3, 0x80FF4000);
        quadFromCamera(frame.overlayQuads(), 5, 0x800000FF);
        assertEquals(inWorld.quads().corners(), frame.quads().corners());
        assertEquals(inWorld.overlayQuads().corners(), frame.overlayQuads().corners());
        assertEquals(1.5F, frame.quads().corners().getFloat(0));
        assertEquals(0, colour(frame.quads().corners(), 4)[3], "an added quad's alpha 0, as given in the world");
    }

    @Test
    void aQuadMayMixCornersInTheWorldAndFromTheCamera() {
        frame.quads().corner(100, 64, -20, 0xFFFFFFFF);
        frame.quads().cornerFromCamera(0, 0, 1, 0xFFFFFFFF);
        frame.additiveQuads().corner(101, 64, -19, 0xFFFFFFFF);
        assertEquals(0, frame.quads().size(), "three corners are no quad yet");
        frame.additiveQuads().cornerFromCamera(1, 0, 0, 0xFFFFFFFF);
        assertEquals(1, frame.quads().size());
        LitFrame inWorld = new LitFrame(new Matrix4f(), 100, 64, -20, 0F);
        inWorld.quads().corner(100, 64, -20, 0xFFFFFFFF);
        inWorld.quads().corner(100, 64, -19, 0xFFFFFFFF);
        inWorld.additiveQuads().corner(101, 64, -19, 0xFFFFFFFF);
        inWorld.additiveQuads().corner(101, 64, -20, 0xFFFFFFFF);
        assertEquals(inWorld.quads().corners(), frame.quads().corners());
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
        frame.call(LitQuadsTest::quadAndAnotherLeftShort);
        frame.call(called -> quad(called.quads(), 110, 0xFF0000FF));
        assertEquals(2, frame.quads().size());
        ByteBuffer corners = frame.quads().corners();
        assertEquals(10F, corners.getFloat(QUAD_BYTES), "the second mod's first corner starts its own quad");
        assertEquals(255, colour(corners, 4)[2]);
        assertEquals(0, colour(corners, 7)[0]);
    }

    /** A red quad, then two corners of another, left short. */
    private static void quadAndAnotherLeftShort(LitFrame called) {
        quad(called.quads(), 100, 0xFFFF0000);
        called.quads().corner(102, 64, -20, 0xFFFF0000);
        called.quads().corner(102, 64, -19, 0xFFFF0000);
    }

    @Test
    void aQuadLeftShortByACallThatThrowsIsDroppedToo() {
        assertThrows(IllegalStateException.class, () -> frame.call(LitQuadsTest::cornerThenMistake));
        frame.call(called -> quad(called.quads(), 110, 0xFF0000FF));
        assertEquals(1, frame.quads().size());
        assertEquals(10F, frame.quads().corners().getFloat(0));
    }

    /** One corner of a quad, then a mod's mistake. */
    private static void cornerThenMistake(LitFrame called) {
        called.quads().corner(102, 64, -20, 0xFFFF0000);
        throw new IllegalStateException("a mod's mistake");
    }

    @Test
    void everyQuadOfACallThatThrowsIsDroppedAndItsRoomGivenBack() {
        frame.call(called -> quad(called.quads(), 100, 0xFFFF0000));
        assertThrows(IllegalStateException.class, () -> frame.call(LitQuadsTest::quadsOfEveryKindThenMistake));
        frame.call(called -> quad(called.overlayQuads(), 110, 0xFF0000FF));
        assertEquals(2, frame.quads().size(), "the first call's quad and the third's");
        assertEquals(QUAD_BYTES, frame.quads().corners().remaining());
        assertEquals(0F, frame.quads().corners().getFloat(0));
        assertEquals(QUAD_BYTES, frame.overlayQuads().corners().remaining());
        assertEquals(10F, frame.overlayQuads().corners().getFloat(0), "the third call's quad takes the first place");
        frame.call(LitQuadsTest::assertRoomForAllButTwo);
    }

    /** A quad of every kind and a corner, then a mod's mistake. */
    private static void quadsOfEveryKindThenMistake(LitFrame called) {
        quad(called.quads(), 102, 0xFFFF0000);
        quad(called.overlayQuads(), 104, 0xFFFF0000);
        quad(called.additiveQuads(), 106, 0xFFFF0000);
        called.quads().corner(108, 64, -20, 0xFFFF0000);
        throw new IllegalStateException("a mod's mistake");
    }

    /** A call finds room for every quad but the two the frame holds, the dropped quads' room given back. */
    private static void assertRoomForAllButTwo(LitFrame called) {
        assertTrue(called.quads().room(LitQuads.max() - 2), "the dropped quads' room given back");
        assertFalse(called.quads().room(LitQuads.max() - 1));
    }

    @Test
    void roomCountsEveryBatchAndAQuadBegun() {
        for (int at = 0; at < LitQuads.max() - 3; at++) {
            quad(frame.quads(), 100, 0xFFFFFFFF);
        }
        quad(frame.overlayQuads(), 100, 0xFFFFFFFF);
        assertTrue(frame.quads().room(2));
        assertTrue(frame.quads().room(0));
        frame.additiveQuads().corner(100, 64, -20, 0xFFFFFFFF);
        assertTrue(frame.overlayQuads().room(1));
        assertFalse(frame.overlayQuads().room(2), "the quad begun has taken its room");
        assertFalse(frame.quads().room(LitQuads.max()));
    }

    @Test
    void roomForQuadsSaysWhetherAllOfThemGoIn() {
        for (int at = 0; at < LitQuads.max() - 2; at++) {
            quad(frame.quads(), 100, 0xFFFFFFFF);
        }
        assertFalse(frame.overlayQuads().room(3));
        assertTrue(frame.overlayQuads().room(2));
        quad(frame.overlayQuads(), 100, 0xFFFFFFFF);
        quad(frame.overlayQuads(), 100, 0xFFFFFFFF);
        assertEquals(LitQuads.max(), frame.quads().size());
        assertFalse(frame.quads().room(1));
    }

    @Test
    void roomIsAskedForNoneOrMoreAndOnlyWhereACornerMayBeAdded() throws InterruptedException {
        assertThrows(IllegalArgumentException.class, () -> frame.quads().room(-1));
        AtomicReference<LitQuads> kept = new AtomicReference<>();
        frame.call(called -> kept.set(called.quads()));
        assertThrows(IllegalStateException.class, () -> kept.get().room(1));
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        LitFrame another = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
        Thread other = new Thread(() -> another.quads().room(1));
        other.setUncaughtExceptionHandler((thread, failure) -> thrown.set(failure));
        other.start();
        other.join();
        assertTrue(thrown.get() instanceof IllegalStateException);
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
    void overlayQuadsAreKeptApartAndCountedWithTheOthers() {
        quad(frame.quads(), 100, 0xFFFF0000);
        quad(frame.overlayQuads(), 105, 0x800000FF);
        quad(frame.additiveQuads(), 110, 0xFF00FF00);
        assertEquals(3, frame.overlayQuads().size());
        assertEquals(3, frame.quads().size());
        ByteBuffer overlay = frame.overlayQuads().corners();
        assertEquals(QUAD_BYTES, overlay.remaining());
        assertEquals(5F, overlay.getFloat(0));
        assertEquals(128, colour(overlay, 0)[2]);
        assertEquals(128, colour(overlay, 0)[3], "blended by its alpha, as quads() are");
        ByteBuffer others = frame.quads().corners();
        assertEquals(2 * QUAD_BYTES, others.remaining());
        assertEquals(10F, others.getFloat(QUAD_BYTES));
    }

    @Test
    void anOverlayQuadAndAnotherAreBegunSideBySide() {
        frame.quads().corner(100, 64, -20, 0xFFFFFFFF);
        quad(frame.overlayQuads(), 105, 0xFFFFFFFF);
        assertEquals(1, frame.quads().size());
        assertEquals(0, frame.quads().corners().remaining(), "the quad begun first still wants three corners");
        assertEquals(QUAD_BYTES, frame.overlayQuads().corners().remaining());
    }

    @Test
    void theThreeBatchesShareOneCap() {
        for (int at = 0; at < LitQuads.max() - 2; at++) {
            quad(frame.quads(), 100, 0xFFFFFFFF);
        }
        quad(frame.additiveQuads(), 100, 0xFFFFFFFF);
        quad(frame.overlayQuads(), 100, 0xFFFFFFFF);
        assertEquals(LitQuads.max(), frame.overlayQuads().size());
        assertFalse(frame.overlayQuads().corner(100, 64, -20, 0xFFFFFFFF));
        assertFalse(frame.quads().corner(100, 64, -20, 0xFFFFFFFF));
        assertFalse(frame.additiveQuads().corner(100, 64, -20, 0xFFFFFFFF));
        assertEquals(QUAD_BYTES, frame.overlayQuads().corners().remaining());
        assertEquals((LitQuads.max() - 1) * QUAD_BYTES, frame.quads().corners().remaining());
    }

    @Test
    void aQuadBegunTakesTheLastRoomFromTheOtherBatch() {
        for (int at = 0; at < LitQuads.max() - 1; at++) {
            quad(frame.overlayQuads(), 100, 0xFFFFFFFF);
        }
        assertTrue(frame.quads().corner(100, 64, -20, 0xFFFFFFFF));
        assertFalse(frame.overlayQuads().corner(100, 64, -20, 0xFFFFFFFF), "the last quad's room is taken");
        assertEquals(LitQuads.max() - 1, frame.quads().size());
    }

    @Test
    void anOverlayQuadACallLeavesShortGivesItsRoomBack() {
        for (int at = 0; at < LitQuads.max() - 1; at++) {
            quad(frame.quads(), 100, 0xFFFFFFFF);
        }
        frame.call(called -> called.overlayQuads().corner(100, 64, -20, 0xFFFF0000));
        frame.call(called -> quad(called.overlayQuads(), 110, 0xFF0000FF));
        assertEquals(LitQuads.max(), frame.quads().size());
        ByteBuffer overlay = frame.overlayQuads().corners();
        assertEquals(QUAD_BYTES, overlay.remaining());
        assertEquals(10F, overlay.getFloat(0), "the second mod's quad is its own");
    }

    @Test
    void pastTheMostAFrameDrawsAQuadFromTheCameraIsDroppedWhole() {
        for (int at = 0; at < LitQuads.max(); at++) {
            quadFromCamera(frame.quads(), 0, 0xFFFFFFFF);
        }
        assertEquals(LitQuads.max(), frame.quads().size());
        for (int corner = 0; corner < 4; corner++) {
            assertFalse(frame.overlayQuads().cornerFromCamera(0, 0, 0, 0xFFFFFFFF));
        }
        assertEquals(LitQuads.max(), frame.quads().size());
        assertEquals(0, frame.overlayQuads().corners().remaining());
    }

    @Test
    void aQuadFromTheCameraACallLeavesShortIsDropped() {
        frame.call(called -> called.overlayQuads().cornerFromCamera(0, 0, 0, 0xFFFF0000));
        frame.call(called -> quadFromCamera(called.overlayQuads(), 10, 0xFF0000FF));
        assertEquals(1, frame.overlayQuads().size());
        assertEquals(10F, frame.overlayQuads().corners().getFloat(0), "the second mod's quad is its own");
    }

    @Test
    void aCornerFromTheCameraIsAddedOnlyWhereACornerInTheWorldIs() throws InterruptedException {
        AtomicReference<LitQuads> kept = new AtomicReference<>();
        frame.call(called -> kept.set(called.quads()));
        assertThrows(IllegalStateException.class, () -> kept.get().cornerFromCamera(0, 0, 0, 0xFFFFFFFF));
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        LitFrame another = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
        Thread other = new Thread(() -> another.quads().cornerFromCamera(0, 0, 0, 0xFFFFFFFF));
        other.setUncaughtExceptionHandler((thread, failure) -> thrown.set(failure));
        other.start();
        other.join();
        assertTrue(thrown.get() instanceof IllegalStateException);
        assertThrows(IllegalArgumentException.class, () -> another.quads().cornerFromCamera(Float.NaN, 0, 0, 0));
        assertThrows(IllegalArgumentException.class,
            () -> another.quads().cornerFromCamera(0, 0, Float.NEGATIVE_INFINITY, 0));
        assertTrue(another.quads().cornerFromCamera(Float.MAX_VALUE, Float.MAX_VALUE, 0, 0), "far, yet finite");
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
