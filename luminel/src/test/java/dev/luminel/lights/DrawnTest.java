package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.backend.DrawnLight;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Whether a light is drawn in the frame being drawn, and how strongly, which a mod keeping a fallback for each light
 * asks: not before a frame has shown it, not past the cap, not while the backend holds it back (as one waiting for its
 * first shadow volume), not where no backend draws, not once removed though it fades out; a group's lights given at
 * once answer by position. How strongly is the fade it is drawn at, a flash's whole at once (though a flash, with no
 * handle or position, is asked by nothing), and drawn is exactly drawn at all, so a light taking its place with no time
 * passed, at no fade yet, is not drawn. A mod's renderer asks before the frame's lights are chosen, so the fade is
 * worked out from the last frame's and the game's timer, by the engine's clock, as the frame then draws it.
 */
class DrawnTest {
    /** A backend showing every light it is handed. */
    private static final Predicate<DrawnLight> SHOWS_ALL = light -> true;
    /** How close two fades must be to count as the same. */
    private static final float CLOSE = 1e-5F;

    private LightRegistry registry;
    private LightGroup lamps;
    /** Whether the lamps' pose shows them, for the tests that hide them so. */
    private boolean poseShows = true;

    /** A fresh registry, a frame drawn first, so that a tick passes before the frame each test draws next. */
    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        lamps = LuminelApi.owner("mymod").group();
        TestEngine.frame(registry, 8, 0F);
    }

    @Test
    void aLightIsNotDrawnUntilAFrameHasShownIt() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        assertFalse(lamp.drawn());
        drawFrame(8, SHOWS_ALL);
        assertTrue(lamp.drawn());
    }

    @Test
    void aLightPastTheCapIsNotDrawn() {
        LightHandle near = lamps.add(PointLight.at(2, 0, 0));
        LightHandle far = lamps.add(PointLight.at(20, 0, 0));
        drawFrame(1, SHOWS_ALL);
        assertTrue(near.drawn());
        assertFalse(far.drawn());
    }

    @Test
    void aLightTheBackendHeldBackIsNotDrawnUntilItShowsIt() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        drawFrame(8, light -> false);
        assertFalse(lamp.drawn());
        drawFrame(8, SHOWS_ALL);
        assertTrue(lamp.drawn());
    }

    @Test
    void nothingIsDrawnWhereNoBackendDraws() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        drawFrame(0, SHOWS_ALL);
        assertFalse(lamp.drawn());
    }

    @Test
    void aRemovedLightIsNotDrawnThoughItFadesOut() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        drawFrame(8, SHOWS_ALL);
        lamp.remove();
        drawFrame(8, SHOWS_ALL);
        assertFalse(lamp.drawn());
    }

    @Test
    void aGroupsLightsGivenAtOnceAnswerByPosition() {
        lamps.set(List.of(PointLight.at(20, 0, 0), PointLight.at(2, 0, 0)));
        drawFrame(1, SHOWS_ALL);
        assertFalse(lamps.drawn(0), "past the cap");
        assertTrue(lamps.drawn(1));
        assertFalse(lamps.drawn(2), "no light there");
        assertFalse(lamps.drawn(-1), "no light there");
    }

    @Test
    void aLightShowsTheFadeItWasDrawnAtAndNothingOnceRemoved() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        assertEquals(0F, lamp.shown(), "not drawn yet");
        drawFrame(8, SHOWS_ALL);
        assertEquals(1F / 3, lamp.shown(), CLOSE, "a tick into its fade in");
        drawFrame(8, SHOWS_ALL);
        drawFrame(8, SHOWS_ALL);
        assertEquals(1F, lamp.shown(), CLOSE);
        lamp.remove();
        drawFrame(8, SHOWS_ALL);
        assertEquals(0F, lamp.shown(), "removed, though it fades out");
    }

    @Test
    void aLightHeldBackShowsNothing() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        drawFrame(8, light -> false);
        assertEquals(0F, lamp.shown());
    }

    @Test
    void aFlashIsShownWholeFromTheFirstFrameDrawingItAndHoldsNoPosition() {
        lamps.flash(PointLight.at(1, 0, 0), 4);
        lamps.set(List.of(PointLight.at(2, 0, 0)));
        PlacedLight flash = TestEngine.tickAndFrame(registry, 8).stream().map(PlacedLight.class::cast)
            .filter(light -> light.flashTicks > 0).findFirst().orElseThrow();
        assertEquals(1F, flash.shownThisFrame(0F), CLOSE);
        assertEquals(1F / 3, lamps.shown(0), CLOSE, "the group's light fades in");
        assertEquals(0F, lamps.shown(1), "the flash holds no position");
    }

    @Test
    void aLightTakingItsPlaceWithNoTimePassedIsAtNoFadeAndNotDrawn() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        TestEngine.frame(registry, 8, 0F);
        assertEquals(0F, lamp.shown());
        assertFalse(lamp.drawn());
    }

    @Test
    void aGroupsLightsAnswerHowStronglyByPosition() {
        lamps.set(List.of(PointLight.at(20, 0, 0), PointLight.at(2, 0, 0)));
        drawFrame(1, SHOWS_ALL);
        assertEquals(0F, lamps.shown(0), "past the cap");
        assertEquals(1F / 3, lamps.shown(1), CLOSE);
        assertEquals(0F, lamps.shown(2), "no light there");
        assertEquals(0F, lamps.shown(-1), "no light there");
    }

    @Test
    void aLightFadingInShowsTheFadeTheFrameDrawsItAtBeforeTheFrameChoosesIt() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        drawFrame(8, SHOWS_ALL);
        registry.tick();
        TestEngine.timerAt(0.5F);
        float asked = lamp.shown();
        DrawnLight drawn = TestEngine.frame(registry, 8, 0.5F).get(0);
        assertEquals(5F / 6, asked, CLOSE, "a tick and a half on from a third, as a renderer asks during the frame");
        assertEquals(drawn.fade(), asked, CLOSE, "the fade the frame then draws it at");
        assertEquals(drawn.fade(), lamp.shown(), CLOSE, "and still once drawn");
    }

    @Test
    void aLightFadingOutShowsTheFadeTheFrameDrawsItAtBeforeTheFrameChoosesIt() {
        lamps.follow((partialTick, localToWorld) -> poseShows);
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        for (int tick = 0; tick < 4; tick++) {
            drawFrame(8, SHOWS_ALL);
        }
        poseShows = false;
        drawFrame(8, SHOWS_ALL);
        registry.tick();
        TestEngine.timerAt(0.5F);
        float asked = lamp.shown();
        DrawnLight drawn = TestEngine.frame(registry, 8, 0.5F).get(0);
        assertEquals(1F / 6, asked, CLOSE, "a tick and a half on from whole, hidden, as a renderer asks");
        assertEquals(drawn.fade(), asked, CLOSE, "the fade the frame then draws it at, so its fallback never dips");
    }

    /** A tick, then a frame for a backend taking {@code maxLights} and showing the lights {@code shows} says. */
    private void drawFrame(int maxLights, Predicate<DrawnLight> shows) {
        TestEngine.tickAndFrame(registry, maxLights);
        registry.noteShown(shows);
    }
}
