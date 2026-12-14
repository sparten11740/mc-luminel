package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.List;
import java.util.Optional;
import org.joml.Matrix4d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Changes a pose asks for while the frame's lights are chosen, as a pose finding its thing gone clears its group: the
 * frame is chosen whole, and every change is made once it is, in the order asked, drawn from the next frame; reads
 * meanwhile answer as the lights stood.
 */
class ChangesWhileChoosingTest {
    /** Ticks enough for a light to fade fully in. */
    private static final int SETTLE_TICKS = 4;

    private LightRegistry registry;
    /** The group whose pose asks for the changes, lit first, so the groups after it are still to be placed. */
    private HandleLightGroup posed;
    /** A group lit after it. */
    private HandleLightGroup lamps;
    private LightHandle lamp;
    /** What the pose does each time it is asked, besides showing its group where it is put. */
    private Runnable duringPose = () -> { };
    /** The light a pose added, and whether its handle read removed while the frame was chosen. */
    private LightHandle added;
    private boolean addedRemovedDuringPose;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        posed = LuminelApi.owner("mymod").newHandleGroup();
        posed.follow(this::showsAndChanges);
        posed.add(PointLight.at(1, 0, 0));
        lamps = LuminelApi.owner("lamps").newHandleGroup();
        lamp = lamps.add(PointLight.at(2, 0, 0));
    }

    @Test
    void aPoseCannotChangeTheReachOfALightAlreadyChosenForDrawing() {
        lamp.set(PointLight.at(2, 0, 0).reach(8));
        duringPose = () -> lamp.set(PointLight.at(9, 0, 0).reach(0));
        Viewpoint view = new Viewpoint(0, 0, 0, 0F, TestEngine.VIEW_DISTANCE, Sight.EVERYTHING);
        List<? extends DrawnLight> drawn = registry.frame(view, 8, LightKind.all());
        assertEquals(8F, drawn.stream().filter(light -> light.x1() == 2).findFirst().orElseThrow().reach());
        registry.noteShown(light -> true);
        assertEquals(Optional.of(PointLight.at(9, 0, 0).reach(0)), lamp.light());
    }

    @Test
    void aPoseClearingAGroupStopsNoFrameAndTheGroupGoesOnceItIsChosen() {
        duringPose = lamps::clear;
        assertEquals(List.of(1.0, 2.0), xs(TestEngine.frame(registry, 8, 0F)));
        duringPose = () -> { };
        assertEquals(1, registry.count(), "the lamps cleared once the frame was chosen");
        assertFalse(lamp.drawn());
    }

    @Test
    void aPoseLightingAGroupStopsNoFrameAndTheLightIsDrawnFromTheNextFrame() {
        HandleLightGroup sparks = LuminelApi.owner("sparks").newHandleGroup();
        duringPose = () -> sparks.add(PointLight.at(3, 0, 0));
        assertEquals(List.of(1.0, 2.0), xs(TestEngine.frame(registry, 8, 0F)));
        duringPose = () -> { };
        assertEquals(List.of(1.0, 2.0, 3.0), xs(TestEngine.frame(registry, 8, 0F)));
    }

    @Test
    void aPoseRemovingTheLastLightOfAGroupStopsNoFrame() {
        LightHandle lamp = LuminelApi.owner("lamp").newHandleGroup().add(PointLight.at(4, 0, 0));
        duringPose = lamp::remove;
        assertEquals(List.of(1.0, 2.0, 4.0), xs(TestEngine.frame(registry, 8, 0F)));
        assertTrue(lamp.removed());
    }

    @Test
    void changesAreMadeInTheOrderAskedAndReadsAnswerAsTheLightsStood() {
        duringPose = this::addAndSet;
        TestEngine.frame(registry, 8, 0F);
        assertTrue(addedRemovedDuringPose, "the light added was not placed yet while the frame was chosen");
        assertEquals(Optional.of(PointLight.at(6, 0, 0)), added.light());
    }

    @Test
    void aPoseClearingItsOwnGroupHasItsLightFadeOutFromTheNextFrame() {
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        duringPose = posed::clear;
        TestEngine.tickAndFrame(registry, 8);
        duringPose = () -> { };
        assertEquals(1, registry.count(), "the posed group cleared once the frame was chosen");
        assertEquals(List.of(1.0, 2.0), xs(TestEngine.tickAndFrame(registry, 8)), "the cleared light fades out");
    }

    /** Once: adds a light to the lamps, sets it to another, and notes whether its handle read removed meanwhile. */
    private void addAndSet() {
        added = lamps.add(PointLight.at(5, 0, 0));
        added.set(PointLight.at(6, 0, 0));
        addedRemovedDuringPose = added.removed();
        duringPose = () -> { };
    }

    /** The posed group where it is put, shown, doing what the test asks while it is asked. */
    private boolean showsAndChanges(float partialTick, Matrix4d localToWorld) {
        duringPose.run();
        return true;
    }

    /** The first ends of the lights drawn, in order. */
    private static List<Double> xs(List<? extends DrawnLight> drawn) {
        return drawn.stream().map(DrawnLight::x1).sorted().toList();
    }
}
