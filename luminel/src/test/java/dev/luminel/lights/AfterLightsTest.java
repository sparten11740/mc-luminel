package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightStatus;
import dev.luminel.api.LitDrawing;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.engine.EngineSide;
import dev.luminel.api.engine.StatusBuilder;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The moment after the lights, as mods are told of it: each called with the frame, which keeps a copy of its view, in
 * the order handed over; one that throws or calls a method this Luminel lacks is dropped and stops no other, its handle
 * saying so, a quad one leaves short never takes the next one's corners, and one that throws leaves no quad. One
 * removed or handed over while they are called is called or not from the next frame.
 */
class AfterLightsTest {
    /** The status of a frame whose backend lays the light on the picture itself, as Luminel's own renderer does. */
    private static final LightStatus ONTO_PICTURE = new StatusBuilder().backend("depth").drawing(true).afterLights(true)
        .build();

    private LightRegistry registry;
    private final List<String> called = new ArrayList<>();

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        registry.publish(ONTO_PICTURE);
    }

    @Test
    void eachIsCalledWithTheFrameInTheOrderHandedOver() {
        assertFalse(registry.announces());
        List<LitFrame> seen = new ArrayList<>();
        LuminelApi.drawAfterLights(frame -> called.add("first"));
        LuminelApi.drawAfterLights(seen::add);
        assertTrue(registry.announces());
        LitFrame frame = EngineSide.newFrame(new Matrix4f(), 1, 2, 3, 0.5F);
        registry.announce(frame);
        assertEquals(List.of("first"), called);
        assertSame(frame, seen.get(0));
    }

    @Test
    void oneThatThrowsIsNotCalledAgainAndStopsNoOther() {
        LuminelApi.drawAfterLights(frame -> failAfterNoting());
        LuminelApi.drawAfterLights(frame -> called.add("draws"));
        LitFrame frame = EngineSide.newFrame(new Matrix4f(), 0, 0, 0, 0F);
        registry.announce(frame);
        registry.announce(frame);
        assertEquals(List.of("throws", "draws", "draws"), called);
    }

    @Test
    void oneThrowingACheckedExceptionAsKotlinsCodeMayIsNotCalledAgainAndStopsNoOther() {
        LitDrawing throwing = LuminelApi.drawAfterLights(frame -> {
            throw CheckedMistake.thrown();
        });
        LuminelApi.drawAfterLights(frame -> called.add("draws"));
        LitFrame frame = EngineSide.newFrame(new Matrix4f(), 0, 0, 0, 0F);
        registry.announce(frame);
        registry.announce(frame);
        assertEquals(List.of("draws", "draws"), called);
        assertFalse(throwing.calledThisFrame());
    }

    @Test
    void oneCallingWhatThisLuminelLacksIsNotCalledAgainAndStopsNoOther() {
        LuminelApi.drawAfterLights(frame -> failToLinkAfterNoting());
        LuminelApi.drawAfterLights(frame -> called.add("draws"));
        LitFrame frame = EngineSide.newFrame(new Matrix4f(), 0, 0, 0, 0F);
        registry.announce(frame);
        registry.announce(frame);
        assertEquals(List.of("links", "draws", "draws"), called);
    }

    @Test
    void aDrawingThatThrowsIsNoLongerCalledByItsHandleWhileTheOthersStillAre() {
        LitDrawing throwing = LuminelApi.drawAfterLights(frame -> {
            throw new IllegalStateException("a mod's mistake");
        });
        LitDrawing linking = LuminelApi.drawAfterLights(frame -> {
            throw new NoSuchMethodError("a method of a later API");
        });
        LitDrawing drawing = LuminelApi.drawAfterLights(frame -> called.add("draws"));
        assertTrue(throwing.calledThisFrame() && linking.calledThisFrame() && drawing.calledThisFrame(),
            "each called until it throws");
        registry.announce(EngineSide.newFrame(new Matrix4f(), 0, 0, 0, 0F));
        assertFalse(throwing.calledThisFrame(), "dropped, so its mod draws in its own pass");
        assertFalse(linking.calledThisFrame());
        assertTrue(drawing.calledThisFrame());
    }

    @Test
    void aHandleIsCalledOnlyWhileTheFramesBackendLaysTheLightOnThePicture() {
        LitDrawing drawing = LuminelApi.drawAfterLights(frame -> called.add("draws"));
        registry.publish(new StatusBuilder().backend("veil").drawing(true).build());
        assertFalse(drawing.calledThisFrame(), "Veil draws the lights at a moment of its own");
        registry.publish(new StatusBuilder().build());
        assertFalse(drawing.calledThisFrame(), "nothing draws");
        registry.publish(ONTO_PICTURE);
        assertTrue(drawing.calledThisFrame());
    }

    @Test
    void aRemovedDrawingIsNotCalledAgain() {
        LitDrawing removed = LuminelApi.drawAfterLights(frame -> called.add("removed"));
        LitDrawing kept = LuminelApi.drawAfterLights(frame -> called.add("kept"));
        removed.remove();
        removed.remove();
        registry.announce(EngineSide.newFrame(new Matrix4f(), 0, 0, 0, 0F));
        assertEquals(List.of("kept"), called);
        assertFalse(removed.calledThisFrame());
        assertTrue(kept.calledThisFrame());
        kept.remove();
        assertFalse(registry.announces(), "no frame is made for drawings once none is left");
    }

    @Test
    void aDrawingRemovingAnotherAndAddingAThirdWhileCalledChangesWhoIsCalledFromTheNextFrame() {
        List<LitDrawing> handed = new ArrayList<>();
        LuminelApi.drawAfterLights(frame -> swapOnce(handed));
        handed.add(LuminelApi.drawAfterLights(frame -> called.add("second")));
        registry.announce(EngineSide.newFrame(new Matrix4f(), 0, 0, 0, 0F));
        assertEquals(List.of("first", "second"), called, "the frame's drawings as it began, the removed one too");
        assertFalse(handed.get(0).calledThisFrame(), "removed, though called in that frame");
        assertTrue(handed.get(1).calledThisFrame(), "added, though first called in the next frame");
        called.clear();
        registry.announce(EngineSide.newFrame(new Matrix4f(), 0, 0, 0, 0F));
        registry.announce(EngineSide.newFrame(new Matrix4f(), 0, 0, 0, 0F));
        assertEquals(List.of("first", "third", "first", "third"), called);
    }

    /** The first drawing: the first time it is called, it removes the second and hands over a third. */
    private void swapOnce(List<LitDrawing> handed) {
        called.add("first");
        if (handed.size() == 1) {
            handed.get(0).remove();
            handed.add(LuminelApi.drawAfterLights(frame -> called.add("third")));
        }
    }

    @Test
    void aQuadOneModLeavesShortTakesNoCornerOfTheNextMods() {
        LuminelApi.drawAfterLights(AfterLightsTest::cornerThenMistake);
        LuminelApi.drawAfterLights(frame -> frame.beforeTranslucents().corner(1, 0, 0, 0xFFFF0000));
        LuminelApi.drawAfterLights(AfterLightsTest::blueQuad);
        LitFrame frame = EngineSide.newFrame(new Matrix4f(), 0, 0, 0, 0F);
        registry.announce(frame);
        assertEquals(1, frame.beforeTranslucents().size());
        assertEquals(5F, EngineSide.corners(frame.beforeTranslucents()).getFloat(0),
            "the whole quad is the third mod's own");
        assertThrows(IllegalStateException.class, () -> blueQuad(frame), "the calls over, the frame takes no more");
    }

    @Test
    void noQuadOfAModWhoseCallThrowsIsDrawn() {
        LuminelApi.drawAfterLights(AfterLightsTest::blueQuad);
        LuminelApi.drawAfterLights(AfterLightsTest::quadAndOverlayThenMistake);
        LitFrame frame = EngineSide.newFrame(new Matrix4f(), 0, 0, 0, 0F);
        registry.announce(frame);
        assertEquals(1, frame.beforeTranslucents().size(), "the first mod's quad alone");
        assertEquals(5F, EngineSide.corners(frame.beforeTranslucents()).getFloat(0));
        assertEquals(0, EngineSide.corners(frame.afterTranslucents()).remaining());
    }

    /** A drawing that notes its call, then fails as a mod's mistake would. */
    private void failAfterNoting() {
        called.add("throws");
        throw new IllegalStateException("a mod's mistake");
    }

    /** A drawing that notes its call, then calls what this Luminel lacks. */
    private void failToLinkAfterNoting() {
        called.add("links");
        throw new NoSuchMethodError("a method of a later API");
    }

    /** One corner of a quad, then a mod's mistake. */
    private static void cornerThenMistake(LitFrame frame) {
        frame.beforeTranslucents().corner(0, 0, 0, 0xFFFF0000);
        throw new IllegalStateException("a mod's mistake");
    }

    /** A red quad and a red overlay quad, then a mod's mistake, its box half drawn. */
    private static void quadAndOverlayThenMistake(LitFrame frame) {
        redQuad(frame);
        frame.afterTranslucents().corner(2, 0, 0, 0xFFFF0000);
        frame.afterTranslucents().corner(2, 0, 1, 0xFFFF0000);
        frame.afterTranslucents().corner(3, 0, 1, 0xFFFF0000);
        frame.afterTranslucents().corner(3, 0, 0, 0xFFFF0000);
        throw new IllegalStateException("a mod's mistake, its box half drawn");
    }

    private static void redQuad(LitFrame frame) {
        frame.beforeTranslucents().corner(1, 0, 0, 0xFFFF0000);
        frame.beforeTranslucents().corner(1, 0, 1, 0xFFFF0000);
        frame.beforeTranslucents().corner(2, 0, 1, 0xFFFF0000);
        frame.beforeTranslucents().corner(2, 0, 0, 0xFFFF0000);
    }

    private static void blueQuad(LitFrame frame) {
        frame.beforeTranslucents().corner(5, 0, 0, 0xFF0000FF);
        frame.beforeTranslucents().corner(5, 0, 1, 0xFF0000FF);
        frame.beforeTranslucents().corner(6, 0, 1, 0xFF0000FF);
        frame.beforeTranslucents().corner(6, 0, 0, 0xFF0000FF);
    }

    @Test
    void aFrameKeepsACopyOfItsViewAndWhereItsCameraIs() {
        Matrix4f view = new Matrix4f().rotateY(1F);
        LitFrame frame = EngineSide.newFrame(view, 1.5, 64, -3.25, 0.25F);
        view.identity();
        assertEquals(new Matrix4f().rotateY(1F), frame.view());
        assertEquals(1.5, frame.cameraX());
        assertEquals(64, frame.cameraY());
        assertEquals(-3.25, frame.cameraZ());
        assertEquals(0.25F, frame.partialTick());
    }

    @Test
    void nothingToCallIsRefused() {
        assertThrows(NullPointerException.class, () -> LuminelApi.drawAfterLights(null));
    }
}
