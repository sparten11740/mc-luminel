package dev.luminel.lights;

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
 * Whether a light was drawn in the last frame, which a mod keeping a fallback for each light asks: not before a frame
 * has shown it, not past the cap, not while the backend holds it back (as one waiting for its first shadow volume),
 * not where no backend draws, not once removed though it fades out; a group's lights given at once answer by position.
 */
class DrawnTest {
    /** A backend showing every light it is handed. */
    private static final Predicate<DrawnLight> SHOWS_ALL = light -> true;

    private LightRegistry registry;
    private LightGroup lamps;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        lamps = LuminelApi.owner("mymod").group();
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

    /** A tick, then a frame for a backend taking {@code maxLights} and showing the lights {@code shows} says. */
    private void drawFrame(int maxLights, Predicate<DrawnLight> shows) {
        TestEngine.tickAndFrame(registry, maxLights);
        registry.noteShown(shows);
    }
}
