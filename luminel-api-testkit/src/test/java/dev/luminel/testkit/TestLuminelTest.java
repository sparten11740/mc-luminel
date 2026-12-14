package dev.luminel.testkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LightState;
import dev.luminel.api.LitDrawing;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import dev.luminel.api.SegmentLight;
import dev.luminel.api.TexturedQuads;
import dev.luminel.testkit.TestLuminel.Corner;
import dev.luminel.testkit.TestLuminel.Settings;
import dev.luminel.testkit.TestLuminel.Status;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The kit as a mod's test meets it: each start a new session drawing nothing, on the thread that started it, it holds
 * lights by owner, group and index, key or handle, runs leases and flashes by the tick, renewed by every placing call,
 * shows lights from a frame or as told where the status draws them, and calls the drawings after the lights while the
 * status says so, their handles saying which it calls, until it drops them.
 */
class TestLuminelTest {
    private static final PointLight RED = PointLight.at(1, 2, 3).color(0xFF0000);
    private static final PointLight BLUE = PointLight.at(4, 5, 6).color(0x0000FF);
    /** Threads handing drawings over at once, and the drawings each hands over. */
    private static final int HANDING_THREADS = 4;
    private static final int DRAWINGS_A_THREAD = 500;

    private final LightOwner mymod = LuminelApi.owner("mymod");
    private TestLuminel luminel;

    @BeforeEach
    void startLuminel() {
        luminel = TestLuminel.start().status(Status.ownRenderer());
    }

    @Test
    void startingAgainGivesTheSameKitWithNothingPlacedAndNothingDrawnAsLuminelStarts() {
        LightHandle handle = mymod.newHandleGroup().add(RED);
        luminel.visibility(0.5F);
        assertSame(luminel, TestLuminel.start());
        assertTrue(handle.removed());
        assertEquals(List.of(), luminel.lights(mymod));
        assertEquals(List.of(), luminel.calls());
        assertEquals("none", LuminelApi.status().backend());
        assertFalse(LuminelApi.drawing());
        assertEquals(OptionalInt.empty(), LuminelApi.status().maxLights(), "unknown until a frame says");
        LightGroup group = mymod.newGroup();
        group.set(List.of(RED));
        assertEquals(LightState.NEW, group.state(0), "placed since the last frame, as Luminel says whatever draws");
        luminel.frame();
        assertEquals(0F, group.visibility(0));
        assertEquals(LightState.NOT_DRAWABLE, group.state(0));
    }

    @Test
    void theStatusIsBuiltFromNoneOrLuminelsOwnRenderer() {
        assertEquals(Status.ownRenderer().status(), LuminelApi.status());
        assertEquals(OptionalInt.of(256), LuminelApi.status().maxLights());
        assertTrue(LuminelApi.status().draws(SegmentLight.class));
        luminel.status(Status.ownRenderer().backend("veil").maxLights(64).standIns(false));
        assertEquals("veil", LuminelApi.status().backend());
        assertEquals(OptionalInt.of(64), LuminelApi.status().maxLights());
        assertFalse(LuminelApi.status().standIns());
        assertTrue(LuminelApi.status().shadows(), "the rest kept");
        luminel.status(Status.none().drawing(true));
        assertEquals(OptionalInt.empty(), LuminelApi.status().maxLights(), "none's most lights unknown");
        assertEquals(Status.none(), Status.none());
        luminel.status(Status.ownRenderer().drawing(false));
        assertEquals(OptionalInt.empty(), LuminelApi.status().maxLights(), "none while nothing draws");
        luminel.status(Status.ownRenderer().drawing(false).drawing(true));
        assertEquals(OptionalInt.of(256), LuminelApi.status().maxLights(), "the cap given, kept meanwhile");
        assertEquals(Status.ownRenderer(), Status.ownRenderer().drawing(false).drawing(true));
    }

    @Test
    void fullBrightMarksAreKeptByLuminelsOwnRendererAndEachOwnersSayIsNoted() {
        assertTrue(LuminelApi.status().keepsFullBright());
        assertFalse(Status.none().status().keepsFullBright());
        luminel.status(Status.ownRenderer().keepsFullBright(false));
        assertFalse(LuminelApi.status().keepsFullBright());
        LightOwner other = LuminelApi.owner("othermod");
        mymod.marksFullBright(true);
        other.marksFullBright(true);
        other.marksFullBright(false);
        assertTrue(luminel.marksFullBright(mymod));
        assertFalse(luminel.marksFullBright(other));
        assertEquals(List.of("marks full-bright true", "marks full-bright true", "marks full-bright false"),
            luminel.calls());
        luminel.reset();
        assertTrue(luminel.marksFullBright(mymod), "kept as Luminel keeps it");
        mymod.marksFullBright(false);
    }

    @Test
    void lightsAreHeldByOwnerGroupAndIndex() {
        LightGroup strip = mymod.newGroup();
        HandleLightGroup lamp = mymod.newHandleGroup();
        strip.set(List.of(RED, BLUE));
        LightHandle handle = lamp.add(RED);
        assertEquals(List.of(strip, lamp), luminel.groups(mymod));
        assertEquals(List.of(RED, BLUE, RED), luminel.lights(mymod));
        strip.set(List.of(BLUE));
        handle.set(BLUE);
        assertEquals(List.of(BLUE), luminel.lights(strip));
        assertEquals(Optional.of(BLUE), handle.light());
        assertEquals(List.of("set 2 lights", "add " + RED, "set 1 lights", "set " + BLUE), luminel.calls());
        handle.remove();
        assertTrue(handle.removed());
        assertEquals(Optional.empty(), handle.light());
        assertEquals(List.of(strip), luminel.groups(mymod));
        mymod.clear();
        assertEquals(List.of(), luminel.lights(mymod));
    }

    @Test
    void aLightStartsNewAtNoVisibilityUntilAFrameOrTheTestShowsIt() {
        LightHandle lamp = mymod.newHandleGroup().add(RED);
        LightHandle told = mymod.newHandleGroup().add(BLUE);
        assertEquals(LightState.NEW, lamp.state());
        assertEquals(0F, lamp.visibility());
        assertFalse(lamp.inSight());
        luminel.visibility(told, 0.5F);
        assertEquals(LightState.DRAWN, told.state(), "a visibility of its own shows it without a frame");
        luminel.frame();
        assertEquals(LightState.DRAWN, lamp.state());
        assertEquals(1F, lamp.visibility());
        assertTrue(lamp.inSight());
        LightHandle later = mymod.newHandleGroup().add(RED);
        assertEquals(LightState.NEW, later.state(), "placed after the frame");
        luminel.state(later, LightState.PAST_CAP).inSight(later, false);
        assertEquals(LightState.PAST_CAP, later.state());
        assertFalse(later.inSight());
    }

    @Test
    void oneLightSetAloneIsTheListOfIt() {
        LightGroup group = mymod.newGroup();
        group.set(List.of(RED, BLUE));
        group.set(BLUE);
        assertEquals(List.of(BLUE), luminel.lights(group));
    }

    @Test
    void settingsAreLuminelsDefaultsUntilGivenAndReadBackBeforeTheFirstLight() {
        HandleLightGroup group = mymod.newHandleGroup();
        assertEquals(Settings.defaults(), luminel.settings(group));
        assertEquals(LightPriority.NORMAL, luminel.settings(group).priority());
        assertEquals(Optional.empty(), luminel.settings(group).pose(), "world coordinates");
        PoseSource still = (partialTick, localToWorld) -> true;
        group.priority(LightPriority.HIGH).follow(still).lease(20).shadows(false);
        Settings early = Settings.defaults().priority(LightPriority.HIGH).follow(still).lease(20).shadows(false);
        assertEquals(early, luminel.settings(group), "given before the first light");
        assertEquals(Optional.of(still), luminel.settings(group).pose());
        group.add(RED);
        group.smooth(false);
        Settings given = early.smooth(false);
        assertEquals(given, luminel.settings(group));
        assertEquals(given.hashCode(), luminel.settings(group).hashCode());
        assertEquals(OptionalInt.of(20), luminel.settings(group).leaseTicks());
        group.lease(0);
        assertEquals(given.lease(0), luminel.settings(group), "a lease under a tick is none");
        assertEquals(OptionalInt.empty(), luminel.settings(group).leaseTicks());
        group.lease(20).noLease();
        assertEquals(given.noLease(), luminel.settings(group));
    }

    @Test
    void aLeaseTakesTheLightsAwayUnlessRenewedOrSetWithinIt() {
        LightGroup group = mymod.newGroup().lease(3);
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
    void everyPlacingCallRenewsTheLease() {
        HandleLightGroup lamps = mymod.newHandleGroup().lease(2);
        LightHandle lamp = lamps.add(RED);
        luminel.tick();
        lamps.add(BLUE).remove();
        luminel.tick();
        lamp.set(BLUE);
        luminel.tick();
        lamps.flash(RED, 1);
        luminel.tick();
        assertFalse(lamp.removed(), "an add, a handle's set and a flash each renewed it");
        luminel.tick(2);
        assertTrue(lamp.removed());
        KeyedLightGroup<String> keyed = mymod.<String>newKeyedGroup().lease(2);
        for (int tick = 0; tick < 4; tick++) {
            keyed.set(Map.of("a", RED));
            luminel.tick();
        }
        assertEquals(Map.of("a", RED), luminel.keyedLights(keyed));
    }

    @Test
    void aFlashGoesOnceItsTicksHavePassed() {
        HandleLightGroup group = mymod.newHandleGroup();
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
        LightGroup group = mymod.newGroup();
        group.set(List.of(RED, SegmentLight.between(0, 0, 0, 1, 0, 0)));
        LightHandle handle = mymod.newHandleGroup().add(BLUE);
        luminel.frame();
        assertEquals(1F, group.visibility(0));
        assertTrue(handle.drawn());
        luminel.visibility(0.25F).visibility(handle, 0.5F);
        assertEquals(0.25F, group.visibility(1));
        assertEquals(0.5F, handle.visibility());
        luminel.visibility(group, 1, 0F);
        assertFalse(group.drawn(1));
        luminel.status(Status.ownRenderer().kinds(Set.of(SegmentLight.class)));
        assertFalse(handle.drawn());
        luminel.status(Status.none());
        assertEquals(0F, group.visibility(0));
        luminel.status(Status.none().drawing(true).maxLights(0).kinds(Set.of(PointLight.class)));
        assertEquals(0F, group.visibility(0), "a backend drawing no light at once");
        luminel.status(Status.none().drawing(true).kinds(Set.of(PointLight.class)));
        assertEquals(0F, group.visibility(0), "nor before a frame says how many");
        luminel.status(Status.ownRenderer());
        group.set(List.of(RED.reach(0)));
        assertEquals(0F, group.visibility(0), "a light of no reach, as Luminel never draws one");
        assertEquals(LightState.NOT_DRAWABLE, group.state(0));
        assertThrows(IllegalArgumentException.class, () -> luminel.visibility(group, 2, 1F));
        assertThrows(IllegalArgumentException.class, () -> luminel.visibility(1.5F));
    }

    @Test
    void oneDrawingAfterTheLightsThatThrowsIsNotCalledAgainAndItsFailureComesOnceTheOthersAreCalled() {
        List<String> called = new ArrayList<>();
        LuminelApi.drawAfterLights(frame -> failAfterNoting(called));
        LuminelApi.drawAfterLights(frame -> called.add("draws"));
        LitFrame frame = TestLuminel.newFrame(0, 0, 0);
        assertThrows(IllegalStateException.class, () -> luminel.callAfterLights(frame));
        luminel.callAfterLights(frame);
        assertEquals(List.of("throws", "draws", "draws"), called);
    }

    /** A drawing that notes its call, then fails as a mod's mistake would. */
    private static void failAfterNoting(List<String> called) {
        called.add("throws");
        throw new IllegalStateException("a mod's mistake");
    }

    @Test
    void aDrawingsHandleSaysWhetherTheKitCallsIt() {
        LitDrawing throwing = LuminelApi.drawAfterLights(frame -> {
            throw new IllegalStateException("a mod's mistake");
        });
        LitDrawing removed = LuminelApi.drawAfterLights(frame -> { });
        LitDrawing kept = LuminelApi.drawAfterLights(frame -> { });
        assertTrue(throwing.calledThisFrame() && removed.calledThisFrame() && kept.calledThisFrame());
        removed.remove();
        assertEquals(List.of("after lights", "after lights", "after lights", "stop after lights"), luminel.calls());
        assertThrows(IllegalStateException.class,
            () -> luminel.callAfterLights(TestLuminel.newFrame(0, 0, 0)));
        assertFalse(throwing.calledThisFrame(), "dropped once it threw, as in Luminel");
        assertFalse(removed.calledThisFrame());
        assertTrue(kept.calledThisFrame());
        luminel.status(Status.ownRenderer().afterLights(false));
        assertFalse(kept.calledThisFrame(), "not called while the status says the moment is not announced");
        kept.remove();
    }

    @Test
    void droppedDrawingsAreNoLongerCalledAsIfTheyHadThrownWhileThoseHandedOverLaterAre() {
        List<String> called = new ArrayList<>();
        LitDrawing dropped = LuminelApi.drawAfterLights(frame -> called.add("dropped"));
        assertSame(luminel, luminel.dropAfterLights());
        assertFalse(dropped.calledThisFrame(), "the mod's own pass takes over");
        assertEquals(List.of("after lights"), luminel.calls(), "Luminel dropping a drawing is no call of the mod's");
        LitDrawing later = LuminelApi.drawAfterLights(frame -> called.add("later"));
        luminel.reset();
        luminel.status(Status.ownRenderer());
        assertFalse(dropped.calledThisFrame(), "a reset hands nothing back");
        assertTrue(later.calledThisFrame(), "a reset keeps the drawings");
        luminel.callAfterLights(TestLuminel.newFrame(0, 0, 0));
        assertEquals(List.of("later"), called);
    }

    @Test
    void startingAgainDropsTheDrawingsOfTestsBefore() {
        List<String> called = new ArrayList<>();
        LitDrawing before = LuminelApi.drawAfterLights(frame -> called.add("before"));
        assertSame(luminel, TestLuminel.start());
        assertFalse(before.calledThisFrame(), "each test begins with none");
        assertEquals(List.of(), luminel.calls(), "Luminel dropping a drawing is no call of the mod's");
        luminel.callAfterLights(TestLuminel.newFrame(0, 0, 0));
        assertEquals(List.of(), called);
    }

    @Test
    void startingAgainBeginsASessionWithoutTheGroupsMarksOrDrawingsOfTheOneBefore() {
        LightGroup strip = mymod.newGroup().priority(LightPriority.HIGH);
        strip.set(List.of(RED));
        LightHandle lamp = mymod.newHandleGroup().add(BLUE);
        mymod.marksFullBright(true);
        LitDrawing drawing = LuminelApi.drawAfterLights(frame -> { });
        assertSame(luminel, TestLuminel.start());
        luminel.status(Status.ownRenderer());
        assertEquals(List.of(), luminel.groups(mymod));
        assertTrue(lamp.removed());
        assertFalse(luminel.marksFullBright(mymod), "a mod marks again in each session");
        assertFalse(drawing.calledThisFrame());
        strip.set(List.of(BLUE));
        assertEquals(List.of("set 1 lights"), luminel.calls(), "the group's settings went with its first light");
        assertEquals(LightPriority.HIGH, luminel.settings(strip).priority(), "kept by the group, as it holds them");
        assertEquals(List.of(BLUE), luminel.lights(mymod));
    }

    @Test
    void eachStartHasTheThreadCallingItPlaceTheLights() throws InterruptedException {
        LightGroup before = mymod.newGroup();
        before.set(List.of(RED));
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicReference<List<Light>> placed = new AtomicReference<>();
        Thread other = new Thread(() -> placeInANewSession(thrown, placed));
        other.start();
        other.join();
        assertNull(thrown.get(), "placed on the thread that started the session");
        assertEquals(List.of(BLUE), placed.get(), "the session before left nothing");
        assertThrows(IllegalStateException.class, () -> before.set(List.of(RED)), "no longer this thread's");
    }

    /** Starts a session on this thread and places a light, noting the owner's lights then or what was thrown. */
    private void placeInANewSession(AtomicReference<Throwable> thrown, AtomicReference<List<Light>> placed) {
        try {
            TestLuminel kit = TestLuminel.start().status(Status.ownRenderer());
            mymod.newHandleGroup().add(BLUE);
            placed.set(kit.lights(mymod));
        } catch (RuntimeException | Error failure) {
            thrown.set(failure);
        }
    }

    @Test
    void aNewFrameHasItsCameraWhereToldAnIdentityViewAndNoPartialTickAndChoosesNoLight() {
        LightHandle lamp = mymod.newHandleGroup().add(RED);
        LitFrame frame = TestLuminel.newFrame(4, 70, -2);
        assertEquals(4, frame.cameraX());
        assertEquals(70, frame.cameraY());
        assertEquals(-2, frame.cameraZ());
        assertEquals(new Matrix4f(), frame.view());
        assertEquals(0F, frame.partialTick());
        assertEquals(0, frame.beforeTranslucents().size());
        luminel.callAfterLights(frame);
        assertEquals(LightState.NEW, lamp.state(), "making or calling a frame chooses no light");
        luminel.frame();
        assertEquals(LightState.DRAWN, lamp.state());
    }

    @Test
    void aNewFrameSeesThroughACopyOfTheViewGivenAndRefusesNone() {
        Matrix4f view = new Matrix4f().rotateY(1F);
        LitFrame frame = TestLuminel.newFrame(view, 0.5, 64, -3.25, 0.25F);
        view.identity();
        assertEquals(new Matrix4f().rotateY(1F), frame.view(), "a copy");
        assertEquals(0.5, frame.cameraX());
        assertEquals(64, frame.cameraY());
        assertEquals(-3.25, frame.cameraZ());
        assertEquals(0.25F, frame.partialTick());
        assertThrows(NullPointerException.class, () -> TestLuminel.newFrame(null, 0, 0, 0, 0F));
    }

    @Test
    void aDrawingRemovingAnotherAndAddingAThirdWhileCalledChangesWhoIsCalledFromTheNextFrame() {
        List<String> called = new ArrayList<>();
        List<LitDrawing> handed = new ArrayList<>();
        LuminelApi.drawAfterLights(frame -> swapOnce(called, handed));
        handed.add(LuminelApi.drawAfterLights(frame -> called.add("second")));
        luminel.callAfterLights(TestLuminel.newFrame(0, 0, 0));
        assertEquals(List.of("first", "second"), called, "the frame's drawings as it began, the removed one too");
        assertFalse(handed.get(0).calledThisFrame(), "removed, though called in that frame");
        assertTrue(handed.get(1).calledThisFrame(), "added, though first called in the next frame");
        called.clear();
        luminel.callAfterLights(TestLuminel.newFrame(0, 0, 0));
        luminel.callAfterLights(TestLuminel.newFrame(0, 0, 0));
        assertEquals(List.of("first", "third", "first", "third"), called);
    }

    /** The first drawing: the first time it is called, it removes the second and hands over a third. */
    private static void swapOnce(List<String> called, List<LitDrawing> handed) {
        called.add("first");
        if (handed.size() == 1) {
            handed.get(0).remove();
            handed.add(LuminelApi.drawAfterLights(frame -> called.add("third")));
        }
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
        luminel.callAfterLights(TestLuminel.newFrame(0, 0, 0));
        assertEquals(HANDING_THREADS * DRAWINGS_A_THREAD, called.get());
        assertEquals(HANDING_THREADS * DRAWINGS_A_THREAD, luminel.calls().size());
    }

    @Test
    void theQuadsADrawingAddsAreReadBackFromTheFrame() {
        LuminelApi.drawAfterLights(TestLuminelTest::quadAndACornerLeftShort);
        LitFrame frame = TestLuminel.newFrame(new Matrix4f(), 4, 70, -2, 0.5F);
        luminel.callAfterLights(frame);
        assertEquals(1, frame.beforeTranslucents().size(), "the quad left short is dropped, as in Luminel");
        assertEquals(new Corner(5, 70, -1, 0xFFFF0000), TestLuminel.cornersBeforeTranslucents(frame).get(2),
            "the third corner");
        assertEquals(4, TestLuminel.cornersBeforeTranslucents(frame).size());
    }

    /** A red quad from 4 to 5 east and -2 to -1 south, then the first corner of another, left short. */
    private static void quadAndACornerLeftShort(LitFrame frame) {
        frame.beforeTranslucents().corner(4, 70, -2, 0xFFFF0000);
        frame.beforeTranslucents().corner(4, 70, -1, 0xFFFF0000);
        frame.beforeTranslucents().corner(5, 70, -1, 0xFFFF0000);
        frame.beforeTranslucents().corner(5, 70, -2, 0xFFFF0000);
        frame.beforeTranslucents().corner(9, 70, -2, 0xFFFF0000);
    }

    @Test
    void aCornerGivenFromTheCameraReadsBackAtItsPlaceInTheWorld() {
        LitDrawing drawing = LuminelApi.drawAfterLights(TestLuminelTest::quadMostlyFromTheCamera);
        LitFrame frame = TestLuminel.newFrame(new Matrix4f(), 4, 70, -2, 0.5F);
        luminel.callAfterLights(frame);
        drawing.remove();
        assertEquals(List.of(new Corner(4.5, 71, -2.25, 0xFFFF0000), new Corner(4.5, 71, -1.25, 0xFFFF0000),
            new Corner(5.5, 71, -1.25, 0xFFFF0000), new Corner(5.5, 71, -2.25, 0xFFFF0000)),
            TestLuminel.cornersBeforeTranslucents(frame), "the camera added back, as for a corner given in the world");
    }

    /** A red quad, three of its corners given from the frame's camera and one in the world. */
    private static void quadMostlyFromTheCamera(LitFrame frame) {
        frame.beforeTranslucents().cornerFromCamera(0.5F, 1, -0.25F, 0xFFFF0000);
        frame.beforeTranslucents().corner(4.5, 71, -1.25, 0xFFFF0000);
        frame.beforeTranslucents().cornerFromCamera(1.5F, 1, 0.75F, 0xFFFF0000);
        frame.beforeTranslucents().cornerFromCamera(1.5F, 1, -0.25F, 0xFFFF0000);
    }

    @Test
    void aCornerReadsTheColorLuminelDrawsTimesItsAlphaAndNoAlphaWhereItAdds() {
        LitFrame frame = TestLuminel.newFrame(0.25, 64, 0);
        square(frame.beforeTranslucents(), 0x60FFAA33);
        square(frame.additiveBeforeTranslucents(), 0x60FFAA33);
        square(frame.afterTranslucents(), 0x8000FF00);
        List<Corner> corners = TestLuminel.cornersBeforeTranslucents(frame);
        assertEquals(0x60604013, corners.get(0).argb(), "blended: each channel times alpha 96");
        assertEquals(0x60604013, Corner.blended(0x60FFAA33));
        assertEquals(0x00604013, corners.get(4).argb(), "added: the color it adds, alpha 0");
        assertEquals(0x00604013, Corner.added(0x60FFAA33));
        assertEquals(1.5, corners.get(6).x(), 1e-6, "at its place in the world");
        assertEquals(List.of(Corner.blended(0x8000FF00)), TestLuminel.cornersAfterTranslucents(frame).stream()
            .map(Corner::argb).distinct().toList(), "the overlay quads apart");
    }

    /** A square on the ground from 0.5 to 1.5 east and south, in one color. */
    private static void square(LitQuads quads, int argb) {
        quads.corner(0.5, 64, 0.5, argb);
        quads.corner(0.5, 64, 1.5, argb);
        quads.corner(1.5, 64, 1.5, argb);
        quads.corner(1.5, 64, 0.5, argb);
    }

    @Test
    void aTexturedQuadReadsBackItsTextureAndWhereEachCornerSamplesIt() {
        LitFrame frame = TestLuminel.newFrame(0.25, 64, 0);
        square(frame.beforeTranslucents(), 0xFFFF0000);
        TexturedQuads sign = frame.beforeTranslucents().textured("mod:sign");
        sign.corner(0.5, 65, 0.5, 0F, 0F, 0xFFFFFFFF);
        sign.corner(0.5, 65, 1.5, 0F, 1F, 0xFFFFFFFF);
        sign.corner(1.5, 65, 1.5, 1F, 1F, 0xFFFFFFFF);
        sign.corner(1.5, 65, 0.5, 1F, 0F, 0xFFFFFFFF);
        List<Corner> corners = TestLuminel.cornersBeforeTranslucents(frame);
        assertEquals(new Corner(0.5, 64, 0.5, 0xFFFF0000), corners.get(0), "the untextured quad without one");
        assertEquals(new Corner(1.5, 65, 1.5, 1F, 1F, 0xFFFFFFFF, Optional.of("mod:sign")), corners.get(6));
        assertEquals(Optional.empty(), corners.get(0).texture(), "an untextured corner has none");
        assertEquals(8, corners.size(), "both in the one batch");
    }

    @Test
    void theOverlayQuadsADrawingAddsAreReadBackApart() {
        LitDrawing drawing = LuminelApi.drawAfterLights(TestLuminelTest::overlayQuadAroundACorner);
        LitFrame frame = TestLuminel.newFrame(new Matrix4f(), 4, 70, -2, 0.5F);
        luminel.callAfterLights(frame);
        drawing.remove();
        List<Corner> overlay = TestLuminel.cornersAfterTranslucents(frame);
        assertEquals(4, overlay.size(), "one whole quad, apart from those before translucents");
        assertEquals(8, overlay.get(0).x(), "its first corner");
        assertEquals(6, overlay.get(1).x(), "its second, as the other batch's corner between takes none of its place");
        assertEquals(0x80008000, overlay.get(1).argb(), "green times its alpha");
    }

    /** A green quad after translucents from 6 to 7 east, a corner at 8 before it and the other batch's among them. */
    private static void overlayQuadAroundACorner(LitFrame frame) {
        frame.afterTranslucents().corner(8, 71, -2, 0x8000FF00);
        frame.beforeTranslucents().corner(4, 70, -2, 0xFFFF0000);
        frame.afterTranslucents().corner(6, 71, -2, 0x8000FF00);
        frame.afterTranslucents().corner(6, 71, -1, 0x8000FF00);
        frame.afterTranslucents().corner(7, 71, -1, 0x8000FF00);
        frame.afterTranslucents().corner(7, 71, -2, 0x8000FF00);
    }

    @Test
    void whatWasHandedToAfterLightsIsCalledOnlyWhileTheStatusSaysSo() {
        List<Double> called = new ArrayList<>();
        LuminelApi.drawAfterLights(frame -> called.add(frame.cameraX()));
        luminel.callAfterLights(TestLuminel.newFrame(new Matrix4f(), 4, 70, -2, 0.5F));
        luminel.status(Status.ownRenderer().afterLights(false));
        luminel.callAfterLights(TestLuminel.newFrame(new Matrix4f(), 5, 70, -2, 0.5F));
        assertEquals(List.of(4.0), called);
    }
}
