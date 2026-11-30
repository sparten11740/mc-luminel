package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicReference;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/**
 * A frame's quads as a mod adds them and Luminel reads them: corners from the camera, given in the world or from it,
 * colours times their alpha, one count for both views, the batch after translucents apart under the same cap, a quad
 * left short dropped as its mod's call ends, every quad of a call that throws dropped, the cap and the room left under
 * it, and who may add when.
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
        frame.beforeTranslucents().corner(101.5, 64.25, -22, 0xFFFFFFFF);
        quad(frame.beforeTranslucents(), 103, 0xFFFFFFFF);
        ByteBuffer corners = frame.beforeTranslucents().corners();
        assertEquals(ByteOrder.nativeOrder(), corners.order());
        assertTrue(corners.isReadOnly());
        assertEquals(1.5F, corners.getFloat(0));
        assertEquals(0.25F, corners.getFloat(4));
        assertEquals(-2F, corners.getFloat(8));
    }

    @Test
    void aPlaceFarFromTheOriginKeepsItsPrecision() {
        LitFrame far = new LitFrame(new Matrix4f(), 20_000_000, 64, 0, 0F);
        quad(far.beforeTranslucents(), 20_000_000.125, 0xFFFFFFFF);
        assertEquals(0.125F, far.beforeTranslucents().corners().getFloat(0));
    }

    @Test
    void aCornerFromTheCameraIsStoredAsTheSamePlaceInTheWorldIs() {
        LitFrame inWorld = new LitFrame(new Matrix4f(), 100, 64, -20, 0F);
        quad(inWorld.beforeTranslucents(), 101.5, 0x80FF4000);
        quad(inWorld.additiveBeforeTranslucents(), 103, 0x80FF4000);
        quad(inWorld.afterTranslucents(), 105, 0x800000FF);
        quadFromCamera(frame.beforeTranslucents(), 1.5F, 0x80FF4000);
        quadFromCamera(frame.additiveBeforeTranslucents(), 3, 0x80FF4000);
        quadFromCamera(frame.afterTranslucents(), 5, 0x800000FF);
        assertEquals(inWorld.beforeTranslucents().corners(), frame.beforeTranslucents().corners());
        assertEquals(inWorld.afterTranslucents().corners(), frame.afterTranslucents().corners());
        assertEquals(1.5F, frame.beforeTranslucents().corners().getFloat(0));
        assertEquals(0, colour(frame.beforeTranslucents().corners(), 4)[3],
            "an added quad's alpha 0, as given in the world");
    }

    @Test
    void aQuadMayMixCornersInTheWorldAndFromTheCamera() {
        frame.beforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF);
        frame.beforeTranslucents().cornerFromCamera(0, 0, 1, 0xFFFFFFFF);
        frame.additiveBeforeTranslucents().corner(101, 64, -19, 0xFFFFFFFF);
        assertEquals(0, frame.beforeTranslucents().size(), "three corners are no quad yet");
        frame.additiveBeforeTranslucents().cornerFromCamera(1, 0, 0, 0xFFFFFFFF);
        assertEquals(1, frame.beforeTranslucents().size());
        LitFrame inWorld = new LitFrame(new Matrix4f(), 100, 64, -20, 0F);
        inWorld.beforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF);
        inWorld.beforeTranslucents().corner(100, 64, -19, 0xFFFFFFFF);
        inWorld.additiveBeforeTranslucents().corner(101, 64, -19, 0xFFFFFFFF);
        inWorld.additiveBeforeTranslucents().corner(101, 64, -20, 0xFFFFFFFF);
        assertEquals(inWorld.beforeTranslucents().corners(), frame.beforeTranslucents().corners());
    }

    @Test
    void aColourIsStoredTimesItsAlpha() {
        quad(frame.beforeTranslucents(), 100, 0x80FF4000);
        assertEquals(1, frame.beforeTranslucents().size());
        int[] stored = colour(frame.beforeTranslucents().corners(), 0);
        assertEquals(128, stored[0]);
        assertEquals(32, stored[1]);
        assertEquals(0, stored[2]);
        assertEquals(128, stored[3]);
    }

    @Test
    void anAddedQuadKeepsItsStrengthAndHidesNothing() {
        quad(frame.additiveBeforeTranslucents(), 100, 0x80FF4000);
        int[] stored = colour(frame.additiveBeforeTranslucents().corners(), 0);
        assertEquals(128, stored[0]);
        assertEquals(32, stored[1]);
        assertEquals(0, stored[3]);
    }

    @Test
    void bothViewsShareOneCountAndAQuadMayMixThem() {
        quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        frame.additiveBeforeTranslucents().corner(102, 64, -20, 0xFFFFFFFF);
        frame.beforeTranslucents().corner(102, 64, -19, 0xFFFFFFFF);
        frame.additiveBeforeTranslucents().corner(103, 64, -19, 0xFFFFFFFF);
        assertEquals(1, frame.additiveBeforeTranslucents().size(), "three corners are no quad yet");
        frame.beforeTranslucents().corner(103, 64, -20, 0xFFFFFFFF);
        assertEquals(2, frame.beforeTranslucents().size());
        assertEquals(2, frame.additiveBeforeTranslucents().size());
        ByteBuffer corners = frame.beforeTranslucents().corners();
        assertEquals(2 * QUAD_BYTES, corners.remaining());
        assertEquals(0, colour(corners, 4)[3]);
        assertEquals(255, colour(corners, 5)[3]);
    }

    @Test
    void aQuadLeftShortIsNotAmongTheCorners() {
        quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        frame.beforeTranslucents().corner(102, 64, -20, 0xFFFFFFFF);
        assertEquals(1, frame.beforeTranslucents().size());
        assertEquals(QUAD_BYTES, frame.beforeTranslucents().corners().remaining());
    }

    @Test
    void aQuadACallLeavesShortIsDroppedAndTheNextCallStartsAfresh() {
        frame.call(LitQuadsTest::quadAndAnotherLeftShort);
        frame.call(called -> quad(called.beforeTranslucents(), 110, 0xFF0000FF));
        assertEquals(2, frame.beforeTranslucents().size());
        ByteBuffer corners = frame.beforeTranslucents().corners();
        assertEquals(10F, corners.getFloat(QUAD_BYTES), "the second mod's first corner starts its own quad");
        assertEquals(255, colour(corners, 4)[2]);
        assertEquals(0, colour(corners, 7)[0]);
    }

    /** A red quad, then two corners of another, left short. */
    private static void quadAndAnotherLeftShort(LitFrame called) {
        quad(called.beforeTranslucents(), 100, 0xFFFF0000);
        called.beforeTranslucents().corner(102, 64, -20, 0xFFFF0000);
        called.beforeTranslucents().corner(102, 64, -19, 0xFFFF0000);
    }

    @Test
    void aQuadLeftShortByACallThatThrowsIsDroppedToo() {
        assertThrows(IllegalStateException.class, () -> frame.call(LitQuadsTest::cornerThenMistake));
        frame.call(called -> quad(called.beforeTranslucents(), 110, 0xFF0000FF));
        assertEquals(1, frame.beforeTranslucents().size());
        assertEquals(10F, frame.beforeTranslucents().corners().getFloat(0));
    }

    /** One corner of a quad, then a mod's mistake. */
    private static void cornerThenMistake(LitFrame called) {
        called.beforeTranslucents().corner(102, 64, -20, 0xFFFF0000);
        throw new IllegalStateException("a mod's mistake");
    }

    @Test
    void everyQuadOfACallThatThrowsIsDroppedAndItsRoomGivenBack() {
        frame.call(called -> quad(called.beforeTranslucents(), 100, 0xFFFF0000));
        assertThrows(IllegalStateException.class, () -> frame.call(LitQuadsTest::quadsOfEveryKindThenMistake));
        frame.call(called -> quad(called.afterTranslucents(), 110, 0xFF0000FF));
        assertEquals(2, frame.beforeTranslucents().size(), "the first call's quad and the third's");
        assertEquals(QUAD_BYTES, frame.beforeTranslucents().corners().remaining());
        assertEquals(0F, frame.beforeTranslucents().corners().getFloat(0));
        assertEquals(QUAD_BYTES, frame.afterTranslucents().corners().remaining());
        assertEquals(10F, frame.afterTranslucents().corners().getFloat(0),
            "the third call's quad takes the first place");
        frame.call(LitQuadsTest::assertRoomForAllButTwo);
    }

    /** A quad of every kind and a corner, then a mod's mistake. */
    private static void quadsOfEveryKindThenMistake(LitFrame called) {
        quad(called.beforeTranslucents(), 102, 0xFFFF0000);
        quad(called.afterTranslucents(), 104, 0xFFFF0000);
        quad(called.additiveBeforeTranslucents(), 106, 0xFFFF0000);
        called.beforeTranslucents().corner(108, 64, -20, 0xFFFF0000);
        throw new IllegalStateException("a mod's mistake");
    }

    /** A call finds room for every quad but the two the frame holds, the dropped quads' room given back. */
    private static void assertRoomForAllButTwo(LitFrame called) {
        assertTrue(called.beforeTranslucents().room(LitQuads.max() - 2), "the dropped quads' room given back");
        assertFalse(called.beforeTranslucents().room(LitQuads.max() - 1));
    }

    @Test
    void roomCountsEveryBatchAndAQuadBegun() {
        for (int at = 0; at < LitQuads.max() - 3; at++) {
            quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        }
        quad(frame.afterTranslucents(), 100, 0xFFFFFFFF);
        assertTrue(frame.beforeTranslucents().room(2));
        assertTrue(frame.beforeTranslucents().room(0));
        frame.additiveBeforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF);
        assertTrue(frame.afterTranslucents().room(1));
        assertFalse(frame.afterTranslucents().room(2), "the quad begun has taken its room");
        assertFalse(frame.beforeTranslucents().room(LitQuads.max()));
    }

    @Test
    void roomForQuadsSaysWhetherAllOfThemGoIn() {
        for (int at = 0; at < LitQuads.max() - 2; at++) {
            quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        }
        assertFalse(frame.afterTranslucents().room(3));
        assertTrue(frame.afterTranslucents().room(2));
        quad(frame.afterTranslucents(), 100, 0xFFFFFFFF);
        quad(frame.afterTranslucents(), 100, 0xFFFFFFFF);
        assertEquals(LitQuads.max(), frame.beforeTranslucents().size());
        assertFalse(frame.beforeTranslucents().room(1));
    }

    @Test
    void roomIsAskedForNoneOrMoreAndOnlyWhereACornerMayBeAdded() throws InterruptedException {
        assertThrows(IllegalArgumentException.class, () -> frame.beforeTranslucents().room(-1));
        AtomicReference<LitQuads> kept = new AtomicReference<>();
        frame.call(called -> kept.set(called.beforeTranslucents()));
        assertThrows(IllegalStateException.class, () -> kept.get().room(1));
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        LitFrame another = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
        Thread other = new Thread(() -> another.beforeTranslucents().room(1));
        other.setUncaughtExceptionHandler((thread, failure) -> thrown.set(failure));
        other.start();
        other.join();
        assertTrue(thrown.get() instanceof IllegalStateException);
    }

    @Test
    void pastTheMostAFrameDrawsAQuadIsDroppedWhole() {
        LitQuads quads = frame.beforeTranslucents();
        for (int at = 0; at < LitQuads.max(); at++) {
            quad(quads, 100, 0xFFFFFFFF);
        }
        assertEquals(8192, LitQuads.max());
        assertEquals(LitQuads.max(), quads.size());
        for (int corner = 0; corner < 4; corner++) {
            assertFalse(frame.additiveBeforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF));
        }
        assertEquals(LitQuads.max(), quads.size());
        assertEquals(LitQuads.max() * QUAD_BYTES, quads.corners().remaining());
    }

    @Test
    void overlayQuadsAreKeptApartAndCountedWithTheOthers() {
        quad(frame.beforeTranslucents(), 100, 0xFFFF0000);
        quad(frame.afterTranslucents(), 105, 0x800000FF);
        quad(frame.additiveBeforeTranslucents(), 110, 0xFF00FF00);
        assertEquals(3, frame.afterTranslucents().size());
        assertEquals(3, frame.beforeTranslucents().size());
        ByteBuffer overlay = frame.afterTranslucents().corners();
        assertEquals(QUAD_BYTES, overlay.remaining());
        assertEquals(5F, overlay.getFloat(0));
        assertEquals(128, colour(overlay, 0)[2]);
        assertEquals(128, colour(overlay, 0)[3], "blended by its alpha, as those before translucents are");
        ByteBuffer others = frame.beforeTranslucents().corners();
        assertEquals(2 * QUAD_BYTES, others.remaining());
        assertEquals(10F, others.getFloat(QUAD_BYTES));
    }

    @Test
    @SuppressWarnings("deprecation")
    void theOldNamesGiveTheSameBatches() {
        assertSame(frame.beforeTranslucents(), frame.quads());
        assertSame(frame.additiveBeforeTranslucents(), frame.additiveQuads());
        assertSame(frame.afterTranslucents(), frame.overlayQuads());
    }

    @Test
    void anOverlayQuadAndAnotherAreBegunSideBySide() {
        frame.beforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF);
        quad(frame.afterTranslucents(), 105, 0xFFFFFFFF);
        assertEquals(1, frame.beforeTranslucents().size());
        assertEquals(0, frame.beforeTranslucents().corners().remaining(),
            "the quad begun first still wants three corners");
        assertEquals(QUAD_BYTES, frame.afterTranslucents().corners().remaining());
    }

    @Test
    void theThreeBatchesShareOneCap() {
        for (int at = 0; at < LitQuads.max() - 2; at++) {
            quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        }
        quad(frame.additiveBeforeTranslucents(), 100, 0xFFFFFFFF);
        quad(frame.afterTranslucents(), 100, 0xFFFFFFFF);
        assertEquals(LitQuads.max(), frame.afterTranslucents().size());
        assertFalse(frame.afterTranslucents().corner(100, 64, -20, 0xFFFFFFFF));
        assertFalse(frame.beforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF));
        assertFalse(frame.additiveBeforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF));
        assertEquals(QUAD_BYTES, frame.afterTranslucents().corners().remaining());
        assertEquals((LitQuads.max() - 1) * QUAD_BYTES, frame.beforeTranslucents().corners().remaining());
    }

    @Test
    void aQuadBegunTakesTheLastRoomFromTheOtherBatch() {
        for (int at = 0; at < LitQuads.max() - 1; at++) {
            quad(frame.afterTranslucents(), 100, 0xFFFFFFFF);
        }
        assertTrue(frame.beforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF));
        assertFalse(frame.afterTranslucents().corner(100, 64, -20, 0xFFFFFFFF), "the last quad's room is taken");
        assertEquals(LitQuads.max() - 1, frame.beforeTranslucents().size());
    }

    @Test
    void anOverlayQuadACallLeavesShortGivesItsRoomBack() {
        for (int at = 0; at < LitQuads.max() - 1; at++) {
            quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        }
        frame.call(called -> called.afterTranslucents().corner(100, 64, -20, 0xFFFF0000));
        frame.call(called -> quad(called.afterTranslucents(), 110, 0xFF0000FF));
        assertEquals(LitQuads.max(), frame.beforeTranslucents().size());
        ByteBuffer overlay = frame.afterTranslucents().corners();
        assertEquals(QUAD_BYTES, overlay.remaining());
        assertEquals(10F, overlay.getFloat(0), "the second mod's quad is its own");
    }

    @Test
    void pastTheMostAFrameDrawsAQuadFromTheCameraIsDroppedWhole() {
        for (int at = 0; at < LitQuads.max(); at++) {
            quadFromCamera(frame.beforeTranslucents(), 0, 0xFFFFFFFF);
        }
        assertEquals(LitQuads.max(), frame.beforeTranslucents().size());
        for (int corner = 0; corner < 4; corner++) {
            assertFalse(frame.afterTranslucents().cornerFromCamera(0, 0, 0, 0xFFFFFFFF));
        }
        assertEquals(LitQuads.max(), frame.beforeTranslucents().size());
        assertEquals(0, frame.afterTranslucents().corners().remaining());
    }

    @Test
    void aQuadFromTheCameraACallLeavesShortIsDropped() {
        frame.call(called -> called.afterTranslucents().cornerFromCamera(0, 0, 0, 0xFFFF0000));
        frame.call(called -> quadFromCamera(called.afterTranslucents(), 10, 0xFF0000FF));
        assertEquals(1, frame.afterTranslucents().size());
        assertEquals(10F, frame.afterTranslucents().corners().getFloat(0), "the second mod's quad is its own");
    }

    @Test
    void aCornerFromTheCameraIsAddedOnlyWhereACornerInTheWorldIs() throws InterruptedException {
        AtomicReference<LitQuads> kept = new AtomicReference<>();
        frame.call(called -> kept.set(called.beforeTranslucents()));
        assertThrows(IllegalStateException.class, () -> kept.get().cornerFromCamera(0, 0, 0, 0xFFFFFFFF));
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        LitFrame another = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
        Thread other = new Thread(() -> another.beforeTranslucents().cornerFromCamera(0, 0, 0, 0xFFFFFFFF));
        other.setUncaughtExceptionHandler((thread, failure) -> thrown.set(failure));
        other.start();
        other.join();
        assertTrue(thrown.get() instanceof IllegalStateException);
        assertThrows(IllegalArgumentException.class,
            () -> another.beforeTranslucents().cornerFromCamera(Float.NaN, 0, 0, 0));
        assertThrows(IllegalArgumentException.class,
            () -> another.beforeTranslucents().cornerFromCamera(0, 0, Float.NEGATIVE_INFINITY, 0));
        assertTrue(another.beforeTranslucents().cornerFromCamera(Float.MAX_VALUE, Float.MAX_VALUE, 0, 0),
            "far, yet finite");
    }

    @Test
    void aCornerIsTakenUntilTheFrameIsFull() {
        assertTrue(frame.beforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF));
    }

    @Test
    void onceItsCallHasReturnedAFrameTakesNoMoreQuads() {
        AtomicReference<LitQuads> kept = new AtomicReference<>();
        frame.call(called -> kept.set(called.beforeTranslucents()));
        assertThrows(IllegalStateException.class, () -> kept.get().corner(100, 64, -20, 0xFFFFFFFF));
        assertEquals(0, kept.get().size());
    }

    @Test
    void anotherThreadAddsNoQuads() throws InterruptedException {
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread other = new Thread(() -> frame.beforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF));
        other.setUncaughtExceptionHandler((thread, failure) -> thrown.set(failure));
        other.start();
        other.join();
        assertTrue(thrown.get() instanceof IllegalStateException);
    }

    @Test
    void aCornerNowhereIsRefused() {
        assertThrows(IllegalArgumentException.class,
            () -> frame.beforeTranslucents().corner(Double.NaN, 64, -20, 0xFFFFFFFF));
        assertThrows(IllegalArgumentException.class,
            () -> frame.beforeTranslucents().corner(100, Double.POSITIVE_INFINITY, -20, 0xFFFFFFFF));
    }

    @Test
    void aFrameWithoutQuadsHoldsNoCorners() {
        assertEquals(0, frame.beforeTranslucents().size());
        assertEquals(0, frame.beforeTranslucents().corners().remaining());
    }
}
