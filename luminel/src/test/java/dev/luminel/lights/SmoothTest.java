package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Lights changing smoothly between ticks: the colour and intensity last set in a tick are its keyframe, each frame
 * easing from the one before by its partial tick; place and reach are never eased, the cap ranks lights as set, a
 * group not smooth, or turned so, draws each light as set, and a light placed just as one taken away eases from that
 * one's colour as a set on it would.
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
    void eachEndOfARunningColourIsEasedOnItsOwn() {
        LightGroup strip = LuminelApi.owner("mymod").group();
        SegmentLight run = SegmentLight.between(-2, 0, 1, 2, 0, 1);
        strip.set(List.of(run.colours(RED, BLUE)));
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        strip.set(List.of(run.colours(RED, RED)));
        registry.tick();
        DrawnLight drawn = drawnSegment(0.5F);
        assertEquals(String.format("%06x", RED), String.format("%06x", drawn.colour()), "the first end stays");
        assertEquals(String.format("%06x", HALF_RED_HALF_BLUE), String.format("%06x", drawn.endColour()),
            "the second half way from blue to red");
        assertEquals(String.format("%06x", RED), String.format("%06x", drawnSegment(1F).endColour()),
            "and there as the tick ends");
        assertFalse(drawnSegment(1F).coloursRun(), "one colour again");
    }

    @Test
    void aSegmentSetTheOtherWayRoundKeepsItsWayRoundSoNoColourEasesAlongIt() {
        LightGroup strip = LuminelApi.owner("mymod").group();
        LightHandle run = strip.add(SegmentLight.between(-2, 0, 1, 2, 0, 1).colours(RED, BLUE));
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        SegmentLight reversed = SegmentLight.between(2 + 1e-9, 0, 1, -2, 0, 1 - 1e-9).colours(BLUE, RED);
        run.set(reversed);
        registry.tick();
        DrawnLight drawn = drawnSegment(0.5F);
        assertEquals(-2, drawn.x1(), "its first end where it lay, so its volume still fits");
        assertEquals(String.format("%06x", RED), String.format("%06x", drawn.colour()), "red where red was");
        assertEquals(String.format("%06x", BLUE), String.format("%06x", drawn.endColour()), "blue where blue was");
        assertEquals(reversed, run.light(), "read back as set");
    }

    @Test
    void aSegmentWhoseEndsMeetIsKeptAsGiven() {
        LightGroup strip = LuminelApi.owner("mymod").group();
        LightHandle run = strip.add(SegmentLight.between(2, 0, 1, 2, 0, 1).colours(RED, BLUE));
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        run.set(SegmentLight.between(2, 0, 1, 2, 0, 1).colours(BLUE, RED));
        registry.tick();
        DrawnLight drawn = drawnSegment(1F);
        assertEquals(String.format("%06x", BLUE), String.format("%06x", drawn.colour()), "a tie keeps it as given");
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

    @Test
    void aLightPlacedJustAsOneTakenAwayEasesFromItsColourAsASetWould() {
        lamp.remove();
        lamps.add(PointLight.at(1, 0, 0).colour(BLUE).intensity(0.5F));
        assertDrawn(RED, 1F, frame(0.5F), "the one taken away's colour, before the tick's keyframe");
        registry.tick();
        assertDrawn(RED, 1F, frame(0F), "the keyframe before, as the tick begins");
        assertDrawn(HALF_RED_HALF_BLUE, 0.75F, frame(0.5F), "half way through the tick");
        assertDrawn(BLUE, 0.5F, frame(1F), "its own, as the tick ends");
        registry.tick();
        assertDrawn(BLUE, 0.5F, frame(0.5F), "nothing more to ease");
    }

    @Test
    void aLightPlacedJustAsOneTakenAwayInAGroupNotSmoothIsDrawnAsSet() {
        lamps.smooth(false);
        lamp.remove();
        lamps.add(PointLight.at(1, 0, 0).colour(BLUE).intensity(0.5F));
        assertDrawn(BLUE, 0.5F, frame(0F), "the next frame, no tick passed");
    }

    /** The segment drawn at that partial tick, seen from the origin: the light not at the lamp's place. */
    private DrawnLight drawnSegment(float partialTick) {
        return TestEngine.frame(registry, 8, partialTick).stream().filter(light -> light.z1() != 0)
            .findFirst().orElseThrow();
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
