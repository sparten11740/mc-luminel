package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.backend.DrawnLight;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Lights changing smoothly between ticks, as groups do unless told not to: the colour and intensity last set in a
 * client tick are its keyframe, and each frame draws them eased from the keyframe before by its partial tick, at most a
 * tick behind; a light's place and reach are drawn as set from the next frame, never eased; the cap ranks lights as
 * set; a group not smooth draws each light as set from the next frame, and one turned so draws its lights as set at
 * once.
 */
class SmoothTest {
    /** How close two intensities must be to count as the same. */
    private static final float CLOSE = 1e-5F;
    /** Ticks enough for a light to fade fully in. */
    private static final int SETTLE_TICKS = 4;
    private static final int RED = 0xFF0000;
    private static final int GREEN = 0x00FF00;
    private static final int BLUE = 0x0000FF;
    /** Red and blue half and half, each channel rounded half up: what is drawn half way between them. */
    private static final int HALF_RED_HALF_BLUE = 0x800080;

    private LightRegistry registry;
    private LightGroup lamps;
    private LightHandle lamp;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        lamps = LuminelApi.owner("mymod").group();
        lamp = lamps.add(PointLight.at(1, 0, 0).colour(RED));
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
    }

    @Test
    void colourAndIntensityAreEasedOverTheTickFromTheKeyframeBefore() {
        lamp.set(PointLight.at(1, 0, 0).colour(BLUE).intensity(0.5F));
        assertDrawn(RED, 1F, frame(0.5F), "before the tick's keyframe");
        registry.tick();
        assertDrawn(RED, 1F, frame(0F), "the keyframe before, as the tick begins");
        assertDrawn(HALF_RED_HALF_BLUE, 0.75F, frame(0.5F), "half way through the tick");
        assertDrawn(BLUE, 0.5F, frame(1F), "the latest keyframe, as the tick ends");
        registry.tick();
        assertDrawn(BLUE, 0.5F, frame(0.5F), "nothing more to ease");
    }

    @Test
    void onlyTheLastSetOfATickIsItsKeyframe() {
        lamp.set(PointLight.at(1, 0, 0).colour(GREEN));
        lamp.set(PointLight.at(1, 0, 0).colour(BLUE));
        registry.tick();
        assertDrawn(HALF_RED_HALF_BLUE, 1F, frame(0.5F), "red to blue, the green between never drawn");
    }

    @Test
    void aLightsPlaceAndReachAreDrawnAsSetFromTheNextFrame() {
        lamps.set(List.of(PointLight.at(5, 0, 0).colour(BLUE).reach(3)));
        DrawnLight drawn = frame(0.5F);
        assertEquals(5, drawn.x1(), "moved at once, never swept across");
        assertEquals(3F, drawn.reach());
        assertEquals(RED, drawn.colour(), "its colour waits for the tick's keyframe");
        assertEquals(PointLight.at(5, 0, 0).colour(BLUE).reach(3), lamp.light(), "read back as set");
    }

    @Test
    void theCapRanksLightsAsSetNotAsEased() {
        lamps.add(PointLight.at(3, 0, 0));
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 1);
        }
        lamp.set(PointLight.at(1, 0, 0).colour(RED).intensity(0.01F));
        registry.tick();
        PlacedLight dimmed = (PlacedLight) TestEngine.frame(registry, 1, 0F).get(0);
        assertEquals(1F, dimmed.intensity(), CLOSE, "still drawn bright as the tick begins");
        assertFalse(dimmed.chosen, "ranked as set, below the light farther off");
    }

    @Test
    void aGroupNotSmoothDrawsEachLightAsSetFromTheNextFrame() {
        lamps.smooth(false);
        lamp.set(PointLight.at(1, 0, 0).colour(BLUE).intensity(0.5F));
        assertDrawn(BLUE, 0.5F, frame(0F), "the next frame, no tick passed");
    }

    @Test
    void aGroupTurnedNotSmoothDrawsItsLightsAsSetAtOnce() {
        lamp.set(PointLight.at(1, 0, 0).colour(BLUE));
        registry.tick();
        assertDrawn(HALF_RED_HALF_BLUE, 1F, frame(0.5F), "eased");
        lamps.smooth(false);
        assertDrawn(BLUE, 1F, frame(0.5F), "no longer eased");
    }

    @Test
    void aGroupTurnedSmoothAgainEasesFromItsNextTick() {
        lamps.smooth(false);
        lamps.smooth(true);
        lamp.set(PointLight.at(1, 0, 0).colour(BLUE));
        assertDrawn(RED, 1F, frame(0.5F), "the change waits for the tick's keyframe");
        registry.tick();
        assertDrawn(HALF_RED_HALF_BLUE, 1F, frame(0.5F), "eased");
    }

    /** The one light drawn at that partial tick, seen from the origin. */
    private DrawnLight frame(float partialTick) {
        return TestEngine.frame(registry, 8, partialTick).get(0);
    }

    /** Checks the colour and intensity a light was drawn with, saying when. */
    private static void assertDrawn(int colour, float intensity, DrawnLight drawn, String when) {
        assertEquals(String.format("%06x", colour), String.format("%06x", drawn.colour()), when);
        assertEquals(intensity, drawn.intensity(), CLOSE, when);
    }
}
