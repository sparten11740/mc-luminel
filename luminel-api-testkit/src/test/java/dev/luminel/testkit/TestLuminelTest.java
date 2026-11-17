package dev.luminel.testkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitDrawing;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import dev.luminel.api.SegmentLight;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The kit as a mod's test meets it: reset by each start, it holds lights by owner, group and position, runs leases and
 * flashes by the tick, shows lights as told where the status draws them, and calls the drawings after the lights
 * while the status says so, their handles saying which it calls, until it drops them.
 */
class TestLuminelTest {
    private static final PointLight RED = PointLight.at(1, 2, 3).colour(0xFF0000);
    private static final PointLight BLUE = PointLight.at(4, 5, 6).colour(0x0000FF);
    /** Threads handing drawings over at once, and the drawings each hands over. */
    private static final int HANDING_THREADS = 4;
    private static final int DRAWINGS_A_THREAD = 500;

    private final LightOwner mymod = LuminelApi.owner("mymod");
    private TestLuminel luminel;

    @BeforeEach
    void startLuminel() {
        luminel = TestLuminel.start();
    }

    @Test
    void startingAgainGivesTheSameKitWithNothingPlacedAndTheDefaultsBack() {
        LightHandle handle = mymod.group().add(RED);
        luminel.status(LightStatus.none()).shown(0.5F);
        assertSame(luminel, TestLuminel.start());
        assertTrue(handle.removed());
        assertEquals(List.of(), luminel.lights(mymod));
        assertEquals(List.of(), luminel.calls());
        assertEquals("depth", LuminelApi.status().backend());
        assertTrue(LuminelApi.drawing());
    }

    @Test
    void lightsAreHeldByOwnerGroupAndPosition() {
        LightGroup strip = mymod.group();
        LightGroup lamp = mymod.group();
        strip.set(List.of(RED, BLUE));
        LightHandle handle = lamp.add(RED);
        assertEquals(List.of(strip, lamp), luminel.groups(mymod));
        assertEquals(List.of(RED, BLUE, RED), luminel.lights(mymod));
        strip.set(List.of(BLUE));
        handle.set(BLUE);
        assertEquals(List.of(BLUE), luminel.lights(strip));
        assertEquals(BLUE, handle.light());
        assertEquals(List.of("set 2 lights", "add " + RED, "set 1 lights", "set " + BLUE), luminel.calls());
        handle.remove();
        assertTrue(handle.removed());
        assertNull(handle.light());
        assertEquals(List.of(strip), luminel.groups(mymod));
        mymod.clear();
        assertEquals(List.of(), luminel.lights(mymod));
    }

    @Test
    void aGroupsSetKeepsTheHandlesOfThePositionsItKeepsAndRemovesTheRest() {
        LightGroup group = mymod.group();
        LightHandle first = group.add(RED);
        LightHandle second = group.add(RED);
        group.set(List.of(BLUE));
        assertEquals(BLUE, first.light());
        assertTrue(second.removed());
    }

    @Test
    void settingsAreLuminelsDefaultsUntilGiven() {
        LightGroup group = mymod.group();
        assertEquals(new TestLuminel.Settings(LightPriority.NORMAL, null, 0, true, true), luminel.settings(group));
        PoseSource still = (partialTick, localToWorld) -> true;
        group.priority(LightPriority.HIGH).follow(still).lease(20).shadows(false).add(RED);
        group.smooth(false);
        assertEquals(new TestLuminel.Settings(LightPriority.HIGH, still, 20, false, false), luminel.settings(group));
    }

    @Test
    void aLeaseTakesTheLightsAwayUnlessRenewedOrSetWithinIt() {
        LightGroup group = mymod.group().lease(3);
        group.set(List.of(RED));
        luminel.tick(2);
        group.renew();
        luminel.tick(2);
        group.set(List.of(RED));
        luminel.tick(2);
        assertEquals(List.of(RED), luminel.lights(group));
        luminel.tick();
        assertEquals(List.of(), luminel.lights(group));
    }

    @Test
    void aFlashGoesOnceItsTicksHavePassed() {
        LightGroup group = mymod.group();
        group.flash(RED, 2);
        assertEquals(List.of(RED), luminel.flashes(group));
        assertEquals(List.of(), luminel.lights(group));
        luminel.tick();
        assertEquals(List.of(RED), luminel.flashes(group));
        luminel.tick();
        assertEquals(List.of(), luminel.flashes(group));
    }

    @Test
    void lightsAreShownWholeOrAsToldAndNotWhereTheirKindIsNotDrawn() {
        LightGroup group = mymod.group();
        group.set(List.of(RED, SegmentLight.between(0, 0, 0, 1, 0, 0)));
        LightHandle handle = mymod.group().add(BLUE);
        assertEquals(1F, group.shown(0));
        assertTrue(handle.drawn());
        luminel.shown(0.25F).shown(handle, 0.5F);
        assertEquals(0.25F, group.shown(1));
        assertEquals(0.5F, handle.shown());
        luminel.shown(group, 1, 0F);
        assertFalse(group.drawn(1));
        luminel.status(LuminelApi.status().kinds(Set.of(SegmentLight.class)));
        assertFalse(handle.drawn());
        luminel.status(LightStatus.none());
        assertEquals(0F, group.shown(0));
        luminel.status(LightStatus.none().drawing(true).kinds(Set.of(PointLight.class)));
        assertEquals(0F, group.shown(0), "a backend drawing no light at once");
        assertThrows(IllegalArgumentException.class, () -> luminel.shown(group, 2, 1F));
        assertThrows(IllegalArgumentException.class, () -> luminel.shown(1.5F));
    }

    @Test
    void oneDrawingAfterTheLightsThatThrowsIsNotCalledAgainAndItsFailureComesOnceTheOthersAreCalled() {
        List<String> called = new ArrayList<>();
        LuminelApi.drawAfterLights(frame -> {
            called.add("throws");
            throw new IllegalStateException("a mod's mistake");
        });
        LuminelApi.drawAfterLights(frame -> called.add("draws"));
        LitFrame frame = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
        assertThrows(IllegalStateException.class, () -> luminel.callAfterLights(frame));
        luminel.callAfterLights(frame);
        assertEquals(List.of("throws", "draws", "draws"), called);
    }

    @Test
    void aDrawingsHandleSaysWhetherTheKitCallsIt() {
        LitDrawing throwing = LuminelApi.drawAfterLights(frame -> {
            throw new IllegalStateException("a mod's mistake");
        });
        LitDrawing removed = LuminelApi.drawAfterLights(frame -> { });
        LitDrawing kept = LuminelApi.drawAfterLights(frame -> { });
        assertTrue(throwing.called() && removed.called() && kept.called());
        removed.remove();
        assertEquals(List.of("after lights", "after lights", "after lights", "stop after lights"), luminel.calls());
        assertThrows(IllegalStateException.class,
            () -> luminel.callAfterLights(new LitFrame(new Matrix4f(), 0, 0, 0, 0F)));
        assertFalse(throwing.called(), "dropped once it threw, as in Luminel");
        assertFalse(removed.called());
        assertTrue(kept.called());
        luminel.status(LuminelApi.status().afterLights(false));
        assertFalse(kept.called(), "not called while the status says the moment is not announced");
        kept.remove();
    }

    @Test
    void droppedDrawingsAreNoLongerCalledAsIfTheyHadThrownWhileThoseHandedOverLaterAre() {
        List<String> called = new ArrayList<>();
        LitDrawing dropped = LuminelApi.drawAfterLights(frame -> called.add("dropped"));
        assertSame(luminel, luminel.dropAfterLights());
        assertFalse(dropped.called(), "the mod's own pass takes over");
        assertEquals(List.of("after lights"), luminel.calls(), "Luminel dropping a drawing is no call of the mod's");
        LitDrawing later = LuminelApi.drawAfterLights(frame -> called.add("later"));
        TestLuminel.start();
        assertFalse(dropped.called(), "a reset hands nothing back");
        assertTrue(later.called(), "a reset keeps the drawings");
        luminel.callAfterLights(new LitFrame(new Matrix4f(), 0, 0, 0, 0F));
        assertEquals(List.of("later"), called);
        luminel.dropAfterLights();
    }

    @Test
    void whatIsDrawnAfterTheLightsMayBeHandedOverOnAnyThread() throws InterruptedException {
        AtomicInteger called = new AtomicInteger();
        List<Thread> threads = new ArrayList<>();
        for (int thread = 0; thread < HANDING_THREADS; thread++) {
            threads.add(new Thread(() -> {
                for (int drawing = 0; drawing < DRAWINGS_A_THREAD; drawing++) {
                    LuminelApi.drawAfterLights(frame -> called.incrementAndGet());
                }
            }));
        }
        threads.forEach(Thread::start);
        for (Thread thread : threads) {
            thread.join();
        }
        luminel.callAfterLights(new LitFrame(new Matrix4f(), 0, 0, 0, 0F));
        assertEquals(HANDING_THREADS * DRAWINGS_A_THREAD, called.get());
        assertEquals(HANDING_THREADS * DRAWINGS_A_THREAD, luminel.calls().size());
    }

    @Test
    void theQuadsADrawingAddsAreReadBackFromTheFrame() {
        LuminelApi.drawAfterLights(frame -> {
            frame.quads().corner(4, 70, -2, 0xFFFF0000);
            frame.quads().corner(4, 70, -1, 0xFFFF0000);
            frame.quads().corner(5, 70, -1, 0xFFFF0000);
            frame.quads().corner(5, 70, -2, 0xFFFF0000);
            frame.quads().corner(9, 70, -2, 0xFFFF0000);
        });
        LitFrame frame = new LitFrame(new Matrix4f(), 4, 70, -2, 0.5F);
        luminel.callAfterLights(frame);
        assertEquals(1, frame.quads().size(), "the quad left short is dropped, as in Luminel");
        assertEquals(1F, frame.quads().corners().getFloat(2 * 16), "the third corner, a block east of the camera");
    }

    @Test
    void theOverlayQuadsADrawingAddsAreReadBackApart() {
        LitDrawing drawing = LuminelApi.drawAfterLights(frame -> {
            frame.overlayQuads().corner(8, 71, -2, 0x8000FF00);
            frame.quads().corner(4, 70, -2, 0xFFFF0000);
            frame.overlayQuads().corner(6, 71, -2, 0x8000FF00);
            frame.overlayQuads().corner(6, 71, -1, 0x8000FF00);
            frame.overlayQuads().corner(7, 71, -1, 0x8000FF00);
            frame.overlayQuads().corner(7, 71, -2, 0x8000FF00);
        });
        LitFrame frame = new LitFrame(new Matrix4f(), 4, 70, -2, 0.5F);
        luminel.callAfterLights(frame);
        drawing.remove();
        ByteBuffer overlay = frame.overlayQuads().corners();
        assertEquals(4 * 16, overlay.remaining(), "one whole quad, apart from those of quads()");
        assertEquals(4F, overlay.getFloat(0), "its first corner, four blocks east of the camera");
        assertEquals(2F, overlay.getFloat(16), "its second, as a corner of quads() between takes none of its place");
        assertEquals(128, overlay.get(13) & 0xFF, "green times its alpha");
    }

    @Test
    void whatWasHandedToAfterLightsIsCalledOnlyWhileTheStatusSaysSo() {
        List<Double> called = new ArrayList<>();
        LuminelApi.drawAfterLights(frame -> called.add(frame.cameraX()));
        luminel.callAfterLights(new LitFrame(new Matrix4f(), 4, 70, -2, 0.5F));
        luminel.status(LuminelApi.status().afterLights(false));
        luminel.callAfterLights(new LitFrame(new Matrix4f(), 5, 70, -2, 0.5F));
        assertEquals(List.of(4.0), called);
    }
}
