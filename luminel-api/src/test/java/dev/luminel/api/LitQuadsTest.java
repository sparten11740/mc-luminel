package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/**
 * A frame's quads as a mod adds them and Luminel reads them: corners from the camera, given in the world or from it,
 * colors times their alpha, one count for both views, the batch after translucents apart under the same cap, a quad
 * left short dropped as its mod's call ends, every quad of a call that throws dropped, a clear quad logged, the cap and
 * the room left under it, who may add when, and textured quads among the others, sharing all of that.
 */
class LitQuadsTest {
    private static final int CORNER_BYTES = 24;
    private static final int QUAD_BYTES = 4 * CORNER_BYTES;
    /** Where a corner's u and v start, after its place, and its color, after those. */
    private static final int UV_AT = 12;
    private static final int COLOR_AT = 20;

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

    private static int[] color(ByteBuffer corners, int corner) {
        int at = corner * CORNER_BYTES + COLOR_AT;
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
        assertEquals(0, color(frame.beforeTranslucents().corners(), 4)[3],
            "an added quad's alpha 0, as given in the world");
    }

    @Test
    void aQuadMayMixCornersInTheWorldAndFromTheCamera() {
        frame.beforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF);
        frame.beforeTranslucents().cornerFromCamera(0, 0, 1, 0xFFFFFFFF);
        frame.beforeTranslucents().corner(101, 64, -19, 0xFFFFFFFF);
        assertEquals(0, frame.beforeTranslucents().size(), "three corners are no quad yet");
        frame.beforeTranslucents().cornerFromCamera(1, 0, 0, 0xFFFFFFFF);
        assertEquals(1, frame.beforeTranslucents().size());
        LitFrame inWorld = new LitFrame(new Matrix4f(), 100, 64, -20, 0F);
        inWorld.beforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF);
        inWorld.beforeTranslucents().corner(100, 64, -19, 0xFFFFFFFF);
        inWorld.beforeTranslucents().corner(101, 64, -19, 0xFFFFFFFF);
        inWorld.beforeTranslucents().corner(101, 64, -20, 0xFFFFFFFF);
        assertEquals(inWorld.beforeTranslucents().corners(), frame.beforeTranslucents().corners());
    }

    @Test
    void aColorIsStoredTimesItsAlpha() {
        quad(frame.beforeTranslucents(), 100, 0x80FF4000);
        assertEquals(1, frame.beforeTranslucents().size());
        int[] stored = color(frame.beforeTranslucents().corners(), 0);
        assertEquals(128, stored[0]);
        assertEquals(32, stored[1]);
        assertEquals(0, stored[2]);
        assertEquals(128, stored[3]);
    }

    @Test
    void anAddedQuadKeepsItsStrengthAndHidesNothing() {
        quad(frame.additiveBeforeTranslucents(), 100, 0x80FF4000);
        int[] stored = color(frame.additiveBeforeTranslucents().corners(), 0);
        assertEquals(128, stored[0]);
        assertEquals(32, stored[1]);
        assertEquals(0, stored[3]);
    }

    @Test
    void bothViewsShareOneCountButAQuadKeepsToOne() {
        quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        quad(frame.additiveBeforeTranslucents(), 102, 0xFFFFFFFF);
        assertEquals(2, frame.beforeTranslucents().size());
        assertEquals(2, frame.additiveBeforeTranslucents().size());
        frame.additiveBeforeTranslucents().corner(104, 64, -20, 0xFFFFFFFF);
        assertThrows(IllegalStateException.class, () -> frame.beforeTranslucents().corner(104, 64, -19, 0xFFFFFFFF),
            "a quad begun added is finished added");
        ByteBuffer corners = frame.beforeTranslucents().corners();
        assertEquals(2 * QUAD_BYTES, corners.remaining());
        assertEquals(255, color(corners, 0)[3]);
        assertEquals(0, color(corners, 4)[3]);
    }

    @Test
    void aQuadOfFourClearCornersIsDrawnAsAddedAndLoggedOnceForItsDrawingsClass() {
        List<String> logged = new ArrayList<>();
        Handler noting = new Handler() {
            @Override
            public void publish(LogRecord record) {
                logged.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Consumer<LitFrame> clear = called -> quad(called.beforeTranslucents(), 1, 0x00FFAA33);
        Logger log = Logger.getLogger("luminel");
        log.addHandler(noting);
        try {
            frame.call(clear);
            frame.call(clear);
            frame.call(called -> quad(called.afterTranslucents(), 2, 0x01FFAA33));
        } finally {
            log.removeHandler(noting);
        }
        assertEquals(3, frame.beforeTranslucents().size(), "kept, as any quad is");
        assertEquals(1, logged.size(), "once, and not for a quad with any alpha");
        assertTrue(logged.get(0).startsWith(clear.getClass().getName()), logged.get(0));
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
        assertEquals(255, color(corners, 4)[2]);
        assertEquals(0, color(corners, 7)[0]);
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
        assertTrue(called.beforeTranslucents().room(LitQuads.MAX_QUADS - 2), "the dropped quads' room given back");
        assertFalse(called.beforeTranslucents().room(LitQuads.MAX_QUADS - 1));
    }

    @Test
    void roomCountsEveryBatchAndAQuadBegun() {
        for (int at = 0; at < LitQuads.MAX_QUADS - 3; at++) {
            quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        }
        quad(frame.afterTranslucents(), 100, 0xFFFFFFFF);
        assertTrue(frame.beforeTranslucents().room(2));
        assertTrue(frame.beforeTranslucents().room(0));
        frame.additiveBeforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF);
        assertTrue(frame.afterTranslucents().room(1));
        assertFalse(frame.afterTranslucents().room(2), "the quad begun has taken its room");
        assertFalse(frame.beforeTranslucents().room(LitQuads.MAX_QUADS));
    }

    @Test
    void roomForQuadsSaysWhetherAllOfThemGoIn() {
        for (int at = 0; at < LitQuads.MAX_QUADS - 2; at++) {
            quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        }
        assertFalse(frame.afterTranslucents().room(3));
        assertTrue(frame.afterTranslucents().room(2));
        quad(frame.afterTranslucents(), 100, 0xFFFFFFFF);
        quad(frame.afterTranslucents(), 100, 0xFFFFFFFF);
        assertEquals(LitQuads.MAX_QUADS, frame.beforeTranslucents().size());
        assertFalse(frame.beforeTranslucents().room(1));
    }

    @Test
    void roomHoldsFewerThanNoneAsNoneAndIsAskedOnlyWhereACornerMayBeAdded() throws InterruptedException {
        assertTrue(frame.beforeTranslucents().room(-1));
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
        for (int at = 0; at < LitQuads.MAX_QUADS; at++) {
            quad(quads, 100, 0xFFFFFFFF);
        }
        assertEquals(8192, LitQuads.MAX_QUADS);
        assertEquals(LitQuads.MAX_QUADS, quads.size());
        for (int corner = 0; corner < 4; corner++) {
            assertFalse(frame.additiveBeforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF));
        }
        assertEquals(LitQuads.MAX_QUADS, quads.size());
        assertEquals(LitQuads.MAX_QUADS * QUAD_BYTES, quads.corners().remaining());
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
        assertEquals(128, color(overlay, 0)[2]);
        assertEquals(128, color(overlay, 0)[3], "blended by its alpha, as those before translucents are");
        ByteBuffer others = frame.beforeTranslucents().corners();
        assertEquals(2 * QUAD_BYTES, others.remaining());
        assertEquals(10F, others.getFloat(QUAD_BYTES));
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
        for (int at = 0; at < LitQuads.MAX_QUADS - 2; at++) {
            quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        }
        quad(frame.additiveBeforeTranslucents(), 100, 0xFFFFFFFF);
        quad(frame.afterTranslucents(), 100, 0xFFFFFFFF);
        assertEquals(LitQuads.MAX_QUADS, frame.afterTranslucents().size());
        assertFalse(frame.afterTranslucents().corner(100, 64, -20, 0xFFFFFFFF));
        quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        assertFalse(frame.additiveBeforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF));
        assertEquals(QUAD_BYTES, frame.afterTranslucents().corners().remaining());
        assertEquals((LitQuads.MAX_QUADS - 1) * QUAD_BYTES, frame.beforeTranslucents().corners().remaining());
    }

    @Test
    void aQuadBegunTakesTheLastRoomFromTheOtherBatch() {
        for (int at = 0; at < LitQuads.MAX_QUADS - 1; at++) {
            quad(frame.afterTranslucents(), 100, 0xFFFFFFFF);
        }
        assertTrue(frame.beforeTranslucents().corner(100, 64, -20, 0xFFFFFFFF));
        assertFalse(frame.afterTranslucents().corner(100, 64, -20, 0xFFFFFFFF), "the last quad's room is taken");
        assertEquals(LitQuads.MAX_QUADS - 1, frame.beforeTranslucents().size());
    }

    @Test
    void anOverlayQuadACallLeavesShortGivesItsRoomBack() {
        for (int at = 0; at < LitQuads.MAX_QUADS - 1; at++) {
            quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        }
        frame.call(called -> called.afterTranslucents().corner(100, 64, -20, 0xFFFF0000));
        frame.call(called -> quad(called.afterTranslucents(), 110, 0xFF0000FF));
        assertEquals(LitQuads.MAX_QUADS, frame.beforeTranslucents().size());
        ByteBuffer overlay = frame.afterTranslucents().corners();
        assertEquals(QUAD_BYTES, overlay.remaining());
        assertEquals(10F, overlay.getFloat(0), "the second mod's quad is its own");
    }

    @Test
    void pastTheMostAFrameDrawsAQuadFromTheCameraIsDroppedWhole() {
        for (int at = 0; at < LitQuads.MAX_QUADS; at++) {
            quadFromCamera(frame.beforeTranslucents(), 0, 0xFFFFFFFF);
        }
        assertEquals(LitQuads.MAX_QUADS, frame.beforeTranslucents().size());
        for (int corner = 0; corner < 4; corner++) {
            assertFalse(frame.afterTranslucents().cornerFromCamera(0, 0, 0, 0xFFFFFFFF));
        }
        assertEquals(LitQuads.MAX_QUADS, frame.beforeTranslucents().size());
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
        assertEquals(List.of(), frame.beforeTranslucents().textures());
    }

    /** The same quad as {@link #quad}, sampling the whole texture, its top left at the first corner. */
    private static void texturedQuad(TexturedQuads quads, double x, int argb) {
        quads.corner(x, 64, -20, 0F, 0F, argb);
        quads.corner(x, 64, -19, 0F, 1F, argb);
        quads.corner(x + 1, 64, -19, 1F, 1F, argb);
        quads.corner(x + 1, 64, -20, 1F, 0F, argb);
    }

    @Test
    void aTexturedQuadKeepsItsTextureAndUvAmongTheOthersInTheOrderAdded() {
        quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        texturedQuad(frame.beforeTranslucents().textured("mod:sign"), 102, 0x80FF4000);
        texturedQuad(frame.additiveBeforeTranslucents().textured("mod:glow"), 104, 0x80FF4000);
        texturedQuad(frame.afterTranslucents().textured("mod:sign"), 106, 0xFFFFFFFF);
        ByteBuffer corners = frame.beforeTranslucents().corners();
        assertEquals(Arrays.asList(null, "mod:sign", "mod:glow"), frame.beforeTranslucents().textures());
        assertEquals(List.of("mod:sign"), frame.afterTranslucents().textures(), "the overlay quads apart");
        assertEquals(0F, corners.getFloat(UV_AT), "an untextured corner's uv is 0");
        assertEquals(1F, corners.getFloat(6 * CORNER_BYTES + UV_AT));
        assertEquals(1F, corners.getFloat(6 * CORNER_BYTES + UV_AT + Float.BYTES));
        assertEquals(2F, corners.getFloat(4 * CORNER_BYTES), "in its place");
        assertEquals(List.of(128, 32, 0, 128), List.of(color(corners, 4)[0], color(corners, 4)[1],
            color(corners, 4)[2], color(corners, 4)[3]), "its color times its alpha");
        assertEquals(0, color(corners, 8)[3], "an added textured quad's alpha 0");
    }

    @Test
    void aQuadsCornersAreOfOneTextureAndSampleItAtAFiniteUv() {
        LitQuads quads = frame.beforeTranslucents();
        TexturedQuads sign = quads.textured("mod:sign");
        sign.corner(100, 64, -20, 0F, 0F, 0xFFFFFFFF);
        assertThrows(IllegalStateException.class, () -> quads.corner(100, 64, -19, 0xFFFFFFFF), "untextured");
        assertThrows(IllegalStateException.class,
            () -> quads.textured("mod:glow").corner(100, 64, -19, 0F, 1F, 0xFFFFFFFF), "another texture");
        assertThrows(IllegalStateException.class,
            () -> frame.additiveBeforeTranslucents().textured("mod:sign").corner(100, 64, -19, 0F, 1F, 0xFFFFFFFF),
            "the same texture, added");
        assertThrows(IllegalArgumentException.class, () -> sign.corner(100, 64, -19, Float.NaN, 1F, 0xFFFFFFFF));
        assertThrows(IllegalArgumentException.class,
            () -> sign.cornerFromCamera(0, 0, 1, 0F, Float.POSITIVE_INFINITY, 0xFFFFFFFF));
        quads.textured("mod:sign").corner(100, 64, -19, 0F, 1F, 0xFFFFFFFF);
        sign.corner(101, 64, -19, 1F, 1F, 0xFFFFFFFF);
        sign.corner(101, 64, -20, 1F, 0F, 0xFFFFFFFF);
        assertEquals(List.of("mod:sign"), quads.textures(), "the same texture asked again is the same kind");
        assertTrue(quads.corner(102, 64, -20, 0xFFFFFFFF), "and the next quad may be of another");
    }

    @Test
    void texturedQuadsShareTheCountTheRoomAndTheCap() {
        TexturedQuads sign = frame.afterTranslucents().textured("mod:sign");
        for (int at = 0; at < LitQuads.MAX_QUADS - 2; at++) {
            quad(frame.beforeTranslucents(), 100, 0xFFFFFFFF);
        }
        texturedQuad(sign, 100, 0xFFFFFFFF);
        assertEquals(LitQuads.MAX_QUADS - 1, frame.afterTranslucents().size());
        assertTrue(frame.afterTranslucents().room(1));
        assertFalse(frame.afterTranslucents().room(2));
        quad(frame.additiveBeforeTranslucents(), 100, 0xFFFFFFFF);
        assertFalse(sign.corner(100, 64, -20, 0F, 0F, 0xFFFFFFFF), "a textured quad past the cap is dropped");
        assertFalse(frame.afterTranslucents().room(1));
    }

    @Test
    void aTexturedQuadOfACallThatThrowsIsDroppedWithItsTexture() {
        frame.call(called -> texturedQuad(called.beforeTranslucents().textured("mod:kept"), 100, 0xFFFFFFFF));
        assertThrows(IllegalStateException.class, () -> frame.call(LitQuadsTest::texturedQuadThenMistake));
        assertEquals(List.of("mod:kept"), frame.beforeTranslucents().textures());
    }

    /** A textured quad, then a mod's mistake. */
    private static void texturedQuadThenMistake(LitFrame called) {
        texturedQuad(called.beforeTranslucents().textured("mod:dropped"), 102, 0xFFFFFFFF);
        throw new IllegalStateException("a mod's mistake");
    }

    @Test
    void aTextureIsAskedForOnlyWhereACornerMayBeAdded() {
        assertThrows(IllegalArgumentException.class,
            () -> frame.beforeTranslucents().textured("mod:sign").corner(Double.NaN, 64, -20, 0F, 0F, 0xFFFFFFFF));
        AtomicReference<TexturedQuads> kept = new AtomicReference<>();
        frame.call(called -> kept.set(called.beforeTranslucents().textured("mod:sign")));
        assertThrows(IllegalStateException.class, () -> frame.beforeTranslucents().textured("mod:sign"));
        assertThrows(IllegalStateException.class, () -> kept.get().corner(100, 64, -20, 0F, 0F, 0xFFFFFFFF));
    }

    @Test
    void aTexturesIdIsANamespaceAndAPathOfSegments() {
        LitQuads quads = frame.beforeTranslucents();
        for (String id : Arrays.asList(null, "", "sign", ":sign", "mod:", "Mod:sign", "mod:Sign", "mod:a b", "mod:a:b",
            "mod:a//b", "mod:a/", "mod:/a", "mod:./a", "mod:a/../b", "mod:..")) {
            assertThrows(IllegalArgumentException.class, () -> quads.textured(id), String.valueOf(id));
        }
        for (String id : List.of("mod:sign", "my_mod.x-y:textures/a.b/c-d_e.png", "m:...", "m:a/.b/..c")) {
            assertDoesNotThrow(() -> quads.textured(id), id);
        }
    }
}
