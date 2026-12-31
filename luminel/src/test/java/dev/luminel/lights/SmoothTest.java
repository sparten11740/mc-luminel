package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Lights changing smoothly between ticks: the color, intensity, share, count and falloff last set in a tick are its
 * keyframe, each frame easing from the one before, or from a light not smooth set since, by its partial tick; place and
 * reach are never eased, the cap ranks lights as set, a group not smooth, or turned so, draws each light as set, as
 * does a light not smooth in a smooth group, and a light placed just as one taken away eases from that one's color as a
 * set on it would, unless it is not smooth.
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
    /** Blue and green half and half, the same way. */
    private static final int HALF_BLUE_HALF_GREEN = 0x008080;

    private LightRegistry registry;
    private HandleLightGroup lamps;
    private LightHandle lamp;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        lamps = LuminelApi.owner("mymod").newHandleGroup();
        lamp = lamps.add(PointLight.at(1, 0, 0).color(RED));
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
    }

    @Test
    void colorAndIntensityAreEasedOverTheTickFromTheKeyframeBefore() {
        lamp.set(PointLight.at(1, 0, 0).color(BLUE).intensity(0.5F));
        assertDrawn(RED, 1F, frame(0.5F), "before the tick's keyframe");
        registry.tick(true);
        assertDrawn(RED, 1F, frame(0F), "the keyframe before, as the tick begins");
        assertDrawn(HALF_RED_HALF_BLUE, 0.75F, frame(0.5F), "half way through the tick");
        assertDrawn(BLUE, 0.5F, frame(1F), "the latest keyframe, as the tick ends");
        registry.tick(true);
        assertDrawn(BLUE, 0.5F, frame(0.5F), "nothing more to ease");
    }

    @Test
    void onlyTheLastSetOfATickIsItsKeyframe() {
        lamp.set(PointLight.at(1, 0, 0).color(GREEN));
        lamp.set(PointLight.at(1, 0, 0).color(BLUE));
        registry.tick(true);
        assertDrawn(HALF_RED_HALF_BLUE, 1F, frame(0.5F), "red to blue, the green between never drawn");
    }

    @Test
    void eachEndOfARunningColorIsEasedOnItsOwn() {
        LightGroup strip = LuminelApi.owner("mymod").newGroup();
        SegmentLight run = SegmentLight.between(-2, 0, 1, 2, 0, 1);
        strip.set(List.of(run.colors(RED, BLUE)));
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        strip.set(List.of(run.colors(RED, RED)));
        registry.tick(true);
        DrawnLight drawn = drawnSegment(0.5F);
        assertEquals(String.format("%06x", RED), String.format("%06x", drawn.color()), "the first end stays");
        assertEquals(String.format("%06x", HALF_RED_HALF_BLUE), String.format("%06x", drawn.endColor()),
            "the second half way from blue to red");
        assertEquals(String.format("%06x", RED), String.format("%06x", drawnSegment(1F).endColor()),
            "and there as the tick ends");
        assertFalse(drawnSegment(1F).colorsRun(), "one color again");
    }

    @Test
    void aSegmentSetTheOtherWayRoundKeepsItsWayRoundSoNoColorEasesAlongIt() {
        HandleLightGroup strip = LuminelApi.owner("mymod").newHandleGroup();
        LightHandle run = strip.add(SegmentLight.between(-2, 0, 1, 2, 0, 1).colors(RED, BLUE));
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        SegmentLight reversed = SegmentLight.between(2 + 1e-9, 0, 1, -2, 0, 1 - 1e-9).colors(BLUE, RED);
        run.set(reversed);
        registry.tick(true);
        DrawnLight drawn = drawnSegment(0.5F);
        assertEquals(-2, drawn.x1(), "its first end where it lay, so its volume still fits");
        assertEquals(String.format("%06x", RED), String.format("%06x", drawn.color()), "red where red was");
        assertEquals(String.format("%06x", BLUE), String.format("%06x", drawn.endColor()), "blue where blue was");
        assertEquals(Optional.of(reversed), run.light(), "read back as set");
    }

    @Test
    void aSegmentWhoseEndsMeetIsKeptAsGiven() {
        HandleLightGroup strip = LuminelApi.owner("mymod").newHandleGroup();
        LightHandle run = strip.add(SegmentLight.between(2, 0, 1, 2, 0, 1).colors(RED, BLUE));
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        run.set(SegmentLight.between(2, 0, 1, 2, 0, 1).colors(BLUE, RED));
        registry.tick(true);
        DrawnLight drawn = drawnSegment(1F);
        assertEquals(String.format("%06x", BLUE), String.format("%06x", drawn.color()), "a tie keeps it as given");
    }

    @Test
    void aLightsPlaceAndReachAreDrawnAsSetFromTheNextFrame() {
        lamp.set(PointLight.at(5, 0, 0).color(BLUE).reach(3));
        DrawnLight drawn = frame(0.5F);
        assertEquals(5, drawn.x1(), "moved at once, never swept across");
        assertEquals(3F, drawn.reach());
        assertEquals(RED, drawn.color(), "its color waits for the tick's keyframe");
        assertEquals(Optional.of(PointLight.at(5, 0, 0).color(BLUE).reach(3)), lamp.light(), "read back as set");
    }

    @Test
    void aShareEasesWithIntensitySoTheLightsOwnStrengthHolds() {
        PointLight standing = PointLight.at(1, 0, 0).color(RED).standsIn(true);
        lamp.set(standing);
        registry.tick(true);
        registry.tick(true);
        lamp.set(standing.standInShare(0.25F));
        registry.tick(true);
        float part = 64F / DrawnLight.PART_STEPS;
        for (float progress : new float[] {0F, 0.5F, 1F}) {
            DrawnLight drawn = frame(progress);
            assertEquals(1 + (part - 1) * progress, drawn.blockPart(), CLOSE, "its share eased " + progress);
            assertEquals(1F, drawn.intensity() / drawn.blockPart(), CLOSE,
                "its intensity eased alike, so the shader reads its own strength whole " + progress);
        }
    }

    @Test
    void aCountEasesWithIntensityAsAShareDoes() {
        PointLight standing = PointLight.at(1, 0, 0).color(RED).standsIn(true).standInShare(0.5F);
        lamp.set(standing);
        registry.tick(true);
        registry.tick(true);
        lamp.set(standing.countsAs(4F));
        registry.tick(true);
        float part = 128F / DrawnLight.PART_STEPS;
        for (float progress : new float[] {0F, 0.5F, 1F}) {
            DrawnLight drawn = frame(progress);
            assertEquals(1 + 3 * progress, drawn.countsAs(), CLOSE, "its count eased " + progress);
            assertEquals(part, drawn.blockPart(), CLOSE, "its share kept " + progress);
            assertEquals(1F, drawn.intensity() / (drawn.blockPart() * drawn.countsAs()), CLOSE,
                "its intensity eased alike, so the shader reads its own strength whole " + progress);
        }
    }

    @Test
    void aFalloffEasesLikeIntensity() {
        PointLight gentle = PointLight.at(1, 0, 0).color(RED).falloff(0F);
        lamp.set(gentle);
        registry.tick(true);
        assertEquals(0.75F, frame(0.25F).falloff(), CLOSE, "a quarter of the way");
        assertEquals(0F, frame(1F).falloff(), CLOSE, "there as the tick ends");
        lamp.set(gentle.falloff(1F).smooth(false));
        assertEquals(1F, frame(0F).falloff(), "at once for a light not smooth");
    }

    @Test
    void theCapRanksLightsAsSetNotAsEased() {
        lamps.add(PointLight.at(3, 0, 0));
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 1);
        }
        lamp.set(PointLight.at(1, 0, 0).color(RED).intensity(0.01F));
        registry.tick(true);
        PlacedLight dimmed = (PlacedLight) TestEngine.frame(registry, 1, 0F).get(0);
        assertEquals(1F, dimmed.intensity(), CLOSE, "still drawn bright as the tick begins");
        assertFalse(dimmed.chosen, "ranked as set, below the light farther off");
    }

    @Test
    void aGroupNotSmoothDrawsEachLightAsSetFromTheNextFrame() {
        lamps.smooth(false);
        lamp.set(PointLight.at(1, 0, 0).color(BLUE).intensity(0.5F));
        assertDrawn(BLUE, 0.5F, frame(0F), "the next frame, no tick passed");
    }

    @Test
    void aGroupTurnedNotSmoothDrawsItsLightsAsSetAtOnce() {
        lamp.set(PointLight.at(1, 0, 0).color(BLUE));
        registry.tick(true);
        assertDrawn(HALF_RED_HALF_BLUE, 1F, frame(0.5F), "eased");
        lamps.smooth(false);
        assertDrawn(BLUE, 1F, frame(0.5F), "no longer eased");
    }

    @Test
    void aGroupTurnedSmoothAgainEasesFromItsNextTick() {
        lamps.smooth(false);
        lamps.smooth(true);
        lamp.set(PointLight.at(1, 0, 0).color(BLUE));
        assertDrawn(RED, 1F, frame(0.5F), "the change waits for the tick's keyframe");
        registry.tick(true);
        assertDrawn(HALF_RED_HALF_BLUE, 1F, frame(0.5F), "eased");
    }

    @Test
    void aLightPlacedJustAsOneTakenAwayEasesFromItsColorAsASetWould() {
        lamp.remove();
        lamps.add(PointLight.at(1, 0, 0).color(BLUE).intensity(0.5F));
        assertDrawn(RED, 1F, frame(0.5F), "the one taken away's color, before the tick's keyframe");
        registry.tick(true);
        assertDrawn(RED, 1F, frame(0F), "the keyframe before, as the tick begins");
        assertDrawn(HALF_RED_HALF_BLUE, 0.75F, frame(0.5F), "half way through the tick");
        assertDrawn(BLUE, 0.5F, frame(1F), "its own, as the tick ends");
        registry.tick(true);
        assertDrawn(BLUE, 0.5F, frame(0.5F), "nothing more to ease");
    }

    @Test
    void aLightPlacedJustAsOneTakenAwayEasesFromItsShareAsASetWould() {
        PointLight standing = PointLight.at(1, 0, 0).color(RED).standsIn(true);
        lamp.set(standing.standInShare(0.25F));
        registry.tick(true);
        registry.tick(true);
        lamp.remove();
        lamps.add(standing);
        frame(0.5F);
        registry.tick(true);
        float part = 64F / DrawnLight.PART_STEPS;
        DrawnLight drawn = frame(0.5F);
        assertEquals((part + 1) / 2, drawn.blockPart(), CLOSE, "half way from the one taken away's share");
        assertEquals(1F, drawn.intensity() / drawn.blockPart(), CLOSE, "its intensity eased alike");
    }

    @Test
    void aLightPlacedJustAsOneTakenAwayInAGroupNotSmoothIsDrawnAsSet() {
        lamps.smooth(false);
        lamp.remove();
        lamps.add(PointLight.at(1, 0, 0).color(BLUE).intensity(0.5F));
        assertDrawn(BLUE, 0.5F, frame(0F), "the next frame, no tick passed");
    }

    @Test
    void aLightNotSmoothIsDrawnAsSetFromTheNextFrameInASmoothGroup() {
        lamp.set(PointLight.at(1, 0, 0).color(BLUE).intensity(0.5F).smooth(false));
        assertDrawn(BLUE, 0.5F, frame(0F), "the next frame, no tick passed");
    }

    @Test
    void theGroupsOtherLightsStillEaseBesideOneNotSmooth() {
        LightHandle other = lamps.add(PointLight.at(-1, 0, 0).color(RED));
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        lamp.set(PointLight.at(1, 0, 0).color(BLUE));
        other.set(PointLight.at(-1, 0, 0).color(BLUE).smooth(false));
        registry.tick(true);
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 8, 0.5F);
        assertDrawn(HALF_RED_HALF_BLUE, 1F, at(drawn, 1), "the smooth one eased");
        assertDrawn(BLUE, 1F, at(drawn, -1), "the other drawn as set");
    }

    @Test
    void aLightSetNotSmoothMidEaseDropsTheEasing() {
        lamp.set(PointLight.at(1, 0, 0).color(BLUE));
        registry.tick(true);
        assertDrawn(HALF_RED_HALF_BLUE, 1F, frame(0.5F), "eased");
        lamp.set(PointLight.at(1, 0, 0).color(GREEN).smooth(false));
        assertDrawn(GREEN, 1F, frame(0.5F), "drawn as set at once");
    }

    @Test
    void aLightSetSmoothAgainEasesFromWhatWasDrawnAtItsNextTick() {
        lamp.set(PointLight.at(1, 0, 0).color(BLUE).smooth(false));
        lamp.set(PointLight.at(1, 0, 0).color(GREEN));
        assertDrawn(BLUE, 1F, frame(0.5F), "the light not smooth, until the tick's keyframe");
        registry.tick(true);
        assertDrawn(HALF_BLUE_HALF_GREEN, 1F, frame(0.5F), "eased from it");
        assertDrawn(GREEN, 1F, frame(1F), "the smooth one, as the tick ends");
    }

    @Test
    void aLightNotSmoothPlacedJustAsOneTakenAwayIsDrawnAsSet() {
        lamp.remove();
        lamps.add(PointLight.at(1, 0, 0).color(BLUE).intensity(0.5F).smooth(false));
        assertDrawn(BLUE, 0.5F, frame(0F), "the next frame, no tick passed");
    }

    /** The light drawn at that x of those given. */
    private static DrawnLight at(List<? extends DrawnLight> drawn, double x) {
        return drawn.stream().filter(light -> light.x1() == x).findFirst().orElseThrow();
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

    /** Checks the color and intensity a light was drawn with, saying when. */
    private static void assertDrawn(int color, float intensity, DrawnLight drawn, String when) {
        assertEquals(String.format("%06x", color), String.format("%06x", drawn.color()), when);
        assertEquals(intensity, drawn.intensity(), CLOSE, when);
    }
}
