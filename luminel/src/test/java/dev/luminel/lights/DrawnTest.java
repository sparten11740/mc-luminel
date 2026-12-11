package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Whether a light is drawn this frame, and at what fade, as a mod keeping a fallback asks: not before a frame has shown
 * it, past the cap, while the backend holds it back, where nothing draws, or once removed though it fades out. A mod's
 * renderer asks before the frame's lights are chosen, so the fade is worked out from the last frame's and the game's
 * timer, as the frame then draws it.
 */
class DrawnTest {
    /** A backend showing every light it is handed. */
    private static final Predicate<DrawnLight> SHOWS_ALL = light -> true;
    /** How close two fades must be to count as the same. */
    private static final float CLOSE = 1e-5F;

    private LightRegistry registry;
    private HandleLightGroup lamps;
    private LightGroup strip;
    /** Whether the lamps' pose shows them, for the tests that hide them so. */
    private boolean poseShows = true;

    /** A fresh registry, a frame drawn first, so that a tick passes before the frame each test draws next. */
    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        lamps = LuminelApi.owner("mymod").newHandleGroup();
        strip = LuminelApi.owner("mymod").newGroup();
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
    void aGroupsLightsGivenAtOnceAnswerByIndex() {
        strip.set(List.of(PointLight.at(20, 0, 0), PointLight.at(2, 0, 0)));
        drawFrame(1, SHOWS_ALL);
        assertFalse(strip.drawn(0), "past the cap");
        assertTrue(strip.drawn(1));
        assertFalse(strip.drawn(2), "no light there");
        assertFalse(strip.drawn(-1), "no light there");
    }

    @Test
    void aLightShowsTheFadeItWasDrawnAtAndNothingOnceRemoved() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        assertEquals(0F, lamp.visibility(), "not drawn yet");
        drawFrame(8, SHOWS_ALL);
        assertEquals(1F / 3, lamp.visibility(), CLOSE, "a tick into its fade in");
        drawFrame(8, SHOWS_ALL);
        drawFrame(8, SHOWS_ALL);
        assertEquals(1F, lamp.visibility(), CLOSE);
        lamp.remove();
        drawFrame(8, SHOWS_ALL);
        assertEquals(0F, lamp.visibility(), "removed, though it fades out");
    }

    @Test
    void aLightHeldBackShowsNothing() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        drawFrame(8, light -> false);
        assertEquals(0F, lamp.visibility());
    }

    @Test
    void aFlashIsShownWholeFromTheFirstFrameDrawingItAndHoldsNoIndex() {
        strip.flash(PointLight.at(1, 0, 0), 4);
        strip.set(List.of(PointLight.at(2, 0, 0)));
        PlacedLight flash = TestEngine.tickAndFrame(registry, 8).stream().map(PlacedLight.class::cast)
            .filter(light -> light.flashTicks > 0).findFirst().orElseThrow();
        assertEquals(1F, flash.shownThisFrame(0F), CLOSE);
        assertEquals(1F / 3, strip.visibility(0), CLOSE, "the group's light fades in");
        assertEquals(0F, strip.visibility(1), "the flash holds no index");
    }

    @Test
    void aLightTakingItsPlaceWithNoTimePassedIsAtNoFadeAndNotDrawn() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        TestEngine.frame(registry, 8, 0F);
        assertEquals(0F, lamp.visibility());
        assertFalse(lamp.drawn());
    }

    @Test
    void aGroupsLightsAnswerHowStronglyByIndex() {
        strip.set(List.of(PointLight.at(20, 0, 0), PointLight.at(2, 0, 0)));
        drawFrame(1, SHOWS_ALL);
        assertEquals(0F, strip.visibility(0), "past the cap");
        assertEquals(1F / 3, strip.visibility(1), CLOSE);
        assertEquals(0F, strip.visibility(2), "no light there");
        assertEquals(0F, strip.visibility(-1), "no light there");
    }

    @Test
    void aLightFadingInShowsTheFadeTheFrameDrawsItAtBeforeTheFrameChoosesIt() {
        LightHandle lamp = lamps.add(PointLight.at(1, 0, 0));
        drawFrame(8, SHOWS_ALL);
        registry.tick(true);
        TestEngine.timerAt(0.5F);
        float asked = lamp.visibility();
        DrawnLight drawn = TestEngine.frame(registry, 8, 0.5F).get(0);
        assertEquals(5F / 6, asked, CLOSE, "a tick and a half on from a third, as a renderer asks during the frame");
        assertEquals(drawn.fade(), asked, CLOSE, "the fade the frame then draws it at");
        assertEquals(drawn.fade(), lamp.visibility(), CLOSE, "and still once drawn");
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
        registry.tick(true);
        TestEngine.timerAt(0.5F);
        float asked = lamp.visibility();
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
