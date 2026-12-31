package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Lights as values: built fluently, each step a new light; every finite number held to its range and only NaN and
 * infinity refused; alpha dropped; a spot light aimed down in its default cone until told; a segment's color running
 * from one end to the other; standing in for blocks of a light level, at a share of their light, for a box of blocks;
 * smooth until told not; counting as more lights, held to a count from 1 to the most.
 */
class LightValuesTest {
    /** How close two numbers must be to count as the same. */
    private static final double CLOSE = 1e-12;

    @Test
    void aPointLightIsBuiltFluentlyAndEachStepGivesANewLight() {
        PointLight white = PointLight.at(1, 2, 3);
        PointLight amber = white.color(0xFFAA33).intensity(0.8F).reach(9);
        assertEquals(Light.DEFAULT_COLOR, white.color());
        assertEquals(Light.DEFAULT_INTENSITY, white.intensity());
        assertEquals(Light.DEFAULT_REACH, white.reach());
        assertEquals(0xFFAA33, amber.color());
        assertEquals(0.8F, amber.intensity());
        assertEquals(9F, amber.reach());
        assertEquals(3, amber.movedTo(4, 5, 6).y() - 2);
    }

    @Test
    void positionsThatAreNotFiniteAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> PointLight.at(Double.NaN, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> PointLight.at(0, Double.POSITIVE_INFINITY, 0));
        assertThrows(IllegalArgumentException.class, () -> PointLight.at(0, 0, 0).movedTo(0, 0, Double.NaN));
        assertThrows(IllegalArgumentException.class,
            () -> SegmentLight.between(0, 0, 0, Double.NEGATIVE_INFINITY, 0, 0));
    }

    @Test
    void positionsFarOutKeepTheirPlace() {
        assertEquals(2.0e7 + 0.5, PointLight.at(2.0e7 + 0.5, 64, 0).x());
    }

    @Test
    void aReachOfZeroOrBelowIsHeldAtZeroAndOnlyNaNAndInfinityAreRefused() {
        PointLight light = PointLight.at(0, 0, 0);
        assertEquals(0F, light.reach(0).reach());
        assertEquals(0F, light.reach(-1).reach());
        assertThrows(IllegalArgumentException.class, () -> light.reach(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> light.reach(Float.NEGATIVE_INFINITY));
    }

    @Test
    void aPointOrSegmentLightReachesThirtyTwoBlocks() {
        assertEquals(Light.MAX_REACH, PointLight.at(0, 0, 0).reach(100).reach());
        assertEquals(32F, SegmentLight.between(0, 0, 0, 1, 0, 0).reach(Float.MAX_VALUE).reach());
        assertThrows(IllegalArgumentException.class, () -> PointLight.at(0, 0, 0).reach(Float.POSITIVE_INFINITY));
    }

    @Test
    void aSpotLightReachesNinetySixBlocks() {
        SpotLight far = SpotLight.at(0, 0, 0).reach(100);
        assertEquals(96F, far.reach());
        assertEquals(far, far.reach(far.reach()));
        assertEquals(0F, far.reach(-1).reach());
        assertThrows(IllegalArgumentException.class, () -> far.reach(Float.NaN));
    }

    @Test
    @SuppressWarnings("deprecation")
    void theDeprecatedMethodSetsTheSameReach() {
        SpotLight light = SpotLight.at(0, 0, 0);
        assertEquals(light.reach(20), light.farReach(20));
        assertEquals(light.reach(100), light.farReach(100));
    }

    @Test
    void anIntensityIsHeldFromZeroToOneAndOnlyNaNAndInfinityAreRefused() {
        PointLight light = PointLight.at(0, 0, 0);
        assertEquals(1F, light.intensity(2).intensity());
        assertEquals(0F, light.intensity(-1).intensity());
        assertThrows(IllegalArgumentException.class, () -> light.intensity(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> light.intensity(Float.POSITIVE_INFINITY));
    }

    @Test
    void aColorsAlphaIsDropped() {
        assertEquals(0x102030, PointLight.at(0, 0, 0).color(0xFF102030).color());
    }

    @Test
    void aLightFacesEveryWayUntilGivenAFacingWhichIsMadeUnitLength() {
        PointLight light = PointLight.at(0, 0, 0);
        assertFalse(light.hasFacing());
        PointLight facing = light.facing(0, 0, -5);
        assertTrue(facing.hasFacing());
        assertEquals(-1, facing.facingZ(), CLOSE);
        assertEquals(0, facing.facingX(), CLOSE);
    }

    @Test
    void aFacingOfNoLengthFacesEveryWayAgainAndOnlyNaNAndInfinityAreRefused() {
        PointLight facing = PointLight.at(0, 0, 0).facing(0, 1, 0);
        assertEquals(PointLight.at(0, 0, 0), facing.facing(0, 0, 0));
        assertFalse(facing.facing(0, 0, 0).hasFacing());
        assertFalse(SegmentLight.between(0, 0, 0, 1, 0, 0).facing(0, 1, 0).facing(0, -0.0, 0).hasFacing());
        assertEquals(1, PointLight.at(0, 0, 0).facing(1e-300, 0, 0).facingX(), CLOSE, "a tiny facing still faces");
        assertEquals(1, PointLight.at(0, 0, 0).facing(1e300, 1e300, 0).facingX() * Math.sqrt(2), 1e-9, "a huge too");
        assertThrows(IllegalArgumentException.class, () -> facing.facing(Double.NaN, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> facing.facing(Double.POSITIVE_INFINITY, 0, 0));
    }

    @Test
    void lightsAreEqualWhenEverythingAboutThemIs() {
        assertEquals(PointLight.at(1, 2, 3).color(0xFF0000), PointLight.at(1, 2, 3).color(0xFF0000));
        assertEquals(PointLight.at(1, 2, 3).hashCode(), PointLight.at(1, 2, 3).hashCode());
        assertNotEquals(PointLight.at(1, 2, 3), PointLight.at(1, 2, 3).intensity(0.5F));
        assertNotEquals(PointLight.at(1, 2, 3), SegmentLight.between(1, 2, 3, 1, 2, 3));
        assertEquals(SegmentLight.between(0, 0, 0, 4, 0, 0).facing(0, 1, 0),
            SegmentLight.between(0, 0, 0, 4, 0, 0).facing(0, 3, 0));
    }

    @Test
    void aSpotLightIsAimedStraightDownInItsDefaultConeUntilToldOtherwise() {
        SpotLight spot = SpotLight.at(1, 2, 3);
        assertEquals(-1, spot.aimY(), CLOSE);
        assertEquals(SpotLight.DEFAULT_INNER_ANGLE, spot.innerAngle());
        assertEquals(SpotLight.DEFAULT_OUTER_ANGLE, spot.outerAngle());
        assertEquals(Light.DEFAULT_COLOR, spot.color());
        assertEquals(Light.DEFAULT_REACH, spot.reach());
    }

    @Test
    void aSpotLightsHazeIsClampedKeptWithItsLensByEveryChangeAndPartOfWhatItIs() {
        SpotLight clear = SpotLight.at(1, 2, 3);
        assertEquals(0F, clear.haze());
        assertEquals(1F, clear.haze(1.5F).haze());
        assertEquals(0F, clear.haze(-1).haze());
        assertThrows(IllegalArgumentException.class, () -> clear.haze(Float.NaN));
        SpotLight hazy = clear.haze(0.3F);
        SpotLight changed = hazy.lens(0.5F).movedTo(4, 5, 6).aim(1, 0, 0).cone(10, 20).color(0xFF0000).intensity(0.5F)
            .reach(8).standsIn(true).standInShare(0.5F).countsAs(2).smooth(false).mask(null);
        assertEquals(0.3F, changed.haze());
        assertEquals(0.5F, changed.lens());
        assertNotEquals(clear, hazy);
        assertEquals(hazy, clear.haze(0.3F));
        assertEquals(hazy.hashCode(), clear.haze(0.3F).hashCode());
        assertTrue(hazy.toString().endsWith(", haze 0.3]"), hazy.toString());
        assertFalse(clear.toString().contains("haze"), clear.toString());
        assertEquals(LightKey.at(clear), LightKey.at(hazy));
    }

    @Test
    void aSpotLightsLensIsClampedAndPartOfWhatItIs() {
        SpotLight point = SpotLight.at(1, 2, 3);
        assertEquals(0F, point.lens());
        assertEquals(2F, point.lens(3).lens());
        assertEquals(0F, point.lens(-1).lens());
        assertThrows(IllegalArgumentException.class, () -> point.lens(Float.POSITIVE_INFINITY));
        SpotLight wide = point.lens(0.3F);
        assertEquals(0.3F, wide.haze(0.5F).lens());
        assertNotEquals(point, wide);
        assertEquals(wide, point.lens(0.3F));
        assertEquals(wide.hashCode(), point.lens(0.3F).hashCode());
        assertTrue(wide.toString().endsWith(", lens 0.3]"), wide.toString());
        assertFalse(point.toString().contains("lens"), point.toString());
        assertEquals(LightKey.at(point), LightKey.at(wide));
    }

    @Test
    void aPointAndASpotLightsFalloffIsClampedKeptByEveryChangeAndPartOfWhatItIs() {
        PointLight lamp = PointLight.at(1, 2, 3);
        SpotLight spot = SpotLight.at(1, 2, 3);
        assertEquals(1F, lamp.falloff(), "a new light");
        assertEquals(1F, spot.falloff());
        assertEquals(1F, lamp.falloff(1.5F).falloff());
        assertEquals(0F, spot.falloff(-1).falloff());
        assertThrows(IllegalArgumentException.class, () -> lamp.falloff(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> spot.falloff(Float.POSITIVE_INFINITY));
        PointLight gentle = lamp.falloff(0.5F);
        assertEquals(0.5F, gentle.movedTo(4, 5, 6).facing(1, 0, 0).facing(0, 0, 0).color(0xFF0000).intensity(0.5F)
            .reach(8).standsIn(true).standInShare(0.5F).standInBox(BlockBox.of(4, 5, 6, 4, 5, 6)).countsAs(2)
            .smooth(false).falloff());
        assertEquals(0.5F, spot.falloff(0.5F).movedTo(4, 5, 6).aim(1, 0, 0).cone(10, 20).haze(0.3F).lens(0.5F)
            .mask(null).color(0xFF0000).reach(8).standsIn(true).countsAs(2).smooth(false).falloff());
        assertNotEquals(lamp, gentle);
        assertNotEquals(lamp.hashCode(), gentle.hashCode());
        assertEquals(gentle, PointLight.at(1, 2, 3).falloff(0.5F));
        assertEquals(gentle.hashCode(), PointLight.at(1, 2, 3).falloff(0.5F).hashCode());
        assertTrue(gentle.toString().endsWith(", falloff 0.5]"), gentle.toString());
        assertFalse(lamp.toString().contains("falloff"), lamp.toString());
        assertEquals(LightKey.at(lamp), LightKey.at(gentle));
    }

    @Test
    void aSpotLightIsBuiltFluentlyItsAimMadeUnitLength() {
        SpotLight searchlight = SpotLight.at(1, 2, 3).aim(3, 0, 4).cone(5, 12.5F).color(0xFFF4E0).reach(24);
        assertEquals(0.6, searchlight.aimX(), CLOSE);
        assertEquals(0.8, searchlight.aimZ(), CLOSE);
        assertEquals(5F, searchlight.innerAngle());
        assertEquals(12.5F, searchlight.outerAngle());
        assertEquals(24F, searchlight.reach());
        SpotLight moved = searchlight.movedTo(4, 5, 6).intensity(0.5F);
        assertEquals(5, moved.y());
        assertEquals(12.5F, moved.outerAngle(), "moving and dimming keep the cone");
        assertEquals(0.8, moved.aimZ(), CLOSE, "and the aim");
        assertEquals(searchlight.aim(0, 1, 0), searchlight.aim(0, 2, 0), "only the aim's way counts");
    }

    @Test
    void aSpotLightsAimOfNoLengthKeepsItsAimAndOnlyNaNAndInfinityAreRefused() {
        SpotLight spot = SpotLight.at(0, 0, 0).aim(1, 0, 0);
        assertEquals(spot, spot.aim(0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> spot.aim(Double.NaN, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> spot.aim(0, Double.NEGATIVE_INFINITY, 0));
        assertThrows(IllegalArgumentException.class, () -> SpotLight.at(Double.NaN, 0, 0));
    }

    @Test
    void aConesAnglesAreHeldToTheirRangeAndOnlyNaNAndInfinityAreRefused() {
        SpotLight spot = SpotLight.at(0, 0, 0);
        assertEquals(0F, spot.cone(0, 0).outerAngle(), "an outer cone of nothing");
        assertEquals(SpotLight.MAX_ANGLE, spot.cone(10, 91).outerAngle(), "past a right angle");
        assertEquals(0F, spot.cone(-1, 30).innerAngle(), "an inner cone below nothing");
        assertEquals(30F, spot.cone(40, 30).innerAngle(), "wider within than without, held to the outer");
        assertEquals(30F, spot.cone(40, 30).outerAngle());
        assertThrows(IllegalArgumentException.class, () -> spot.cone(Float.NaN, 30));
        assertThrows(IllegalArgumentException.class, () -> spot.cone(10, Float.POSITIVE_INFINITY));
        assertEquals(30F, spot.cone(30, 30).innerAngle(), "a hard edge");
        assertEquals(SpotLight.MAX_ANGLE, spot.cone(0, 90).outerAngle(), "all that lies before it");
    }

    @Test
    void spotLightsAreEqualWhenTheirConesAreToo() {
        assertEquals(SpotLight.at(1, 2, 3).cone(10, 20), SpotLight.at(1, 2, 3).cone(10, 20));
        assertEquals(SpotLight.at(1, 2, 3).cone(10, 20).hashCode(), SpotLight.at(1, 2, 3).cone(10, 20).hashCode());
        assertNotEquals(SpotLight.at(1, 2, 3).cone(10, 20), SpotLight.at(1, 2, 3).cone(10, 25));
        assertNotEquals(SpotLight.at(1, 2, 3), PointLight.at(1, 2, 3).facing(0, -1, 0));
    }

    @Test
    void aLightStandsInForItsBlocksGameLightOnlyOnceTold() {
        PointLight lamp = PointLight.at(1.5, 2.5, 3.5).color(0x60C8FF);
        assertFalse(lamp.standsIn(), "a new light");
        PointLight standing = lamp.standsIn(true);
        assertTrue(standing.standsIn());
        assertFalse(lamp.standsIn(), "the light it was made from");
        assertNotEquals(lamp, standing, "standing in is part of the light's value");
        assertEquals(standing, lamp.reach(8).standsIn(true), "and of nothing else");
        assertEquals(lamp, standing.standsIn(false));
        assertTrue(standing.color(0xFF0000).intensity(0.5F).reach(3).facing(0, 1, 0).movedTo(4, 5, 6).standsIn(),
            "kept through every other step");
        assertTrue(standing.toString().contains("standing in"), standing.toString());
        assertTrue(SegmentLight.between(0, 0, 0, 4, 0, 0).standsIn(true).standsIn());
        assertTrue(SpotLight.at(0, 0, 0).standsIn(true).cone(10, 20).aim(1, 0, 0).standsIn());
    }

    @Test
    void aLightIsSmoothUntilToldNotAndKeepsItThroughEveryStep() {
        PointLight lamp = PointLight.at(1.5, 2.5, 3.5);
        SegmentLight run = SegmentLight.between(0, 0, 0, 4, 0, 0);
        SpotLight spot = SpotLight.at(0, 0, 0);
        assertTrue(lamp.smooth(), "a new light");
        assertTrue(run.smooth());
        assertTrue(spot.smooth());
        PointLight stepped = lamp.smooth(false);
        assertFalse(stepped.smooth());
        assertTrue(lamp.smooth(), "the light it was made from");
        assertFalse(stepped.color(0xFF0000).intensity(0.5F).reach(3).facing(0, 1, 0).standsIn(true).movedTo(4, 5, 6)
            .standsInFor(7).smooth(), "kept through every other step");
        SegmentLight steppedRun = run.colors(0xFF0000, 0x0000FF).smooth(false);
        assertTrue(run.smooth(), "the run it was made from");
        SegmentLight moved = steppedRun.intensity(0.5F).reach(3).facing(0, 1, 0).standsInFor(7)
            .movedTo(1, 1, 1, 2, 2, 2);
        assertFalse(moved.smooth(), "kept through every other step");
        assertEquals(0x0000FF, moved.endColor(), "with the run's colors");
        assertFalse(steppedRun.colors(0x00FF00, 0xFF00FF).color(0x123456).smooth());
        SpotLight steppedSpot = spot.smooth(false);
        assertTrue(spot.smooth(), "the spot it was made from");
        assertFalse(steppedSpot.cone(10, 20).aim(1, 0, 0).movedTo(1, 2, 3).standsInFor(7).smooth());
    }

    @Test
    void lightsApartOnlyInSmoothingAreUnequal() {
        PointLight lamp = PointLight.at(1, 2, 3).color(0xFF0000);
        assertNotEquals(lamp, lamp.smooth(false), "smoothing is part of the light's value");
        assertNotEquals(lamp.hashCode(), lamp.smooth(false).hashCode());
        assertEquals(lamp, lamp.smooth(false).smooth(true));
        assertEquals(lamp.smooth(false), PointLight.at(1, 2, 3).smooth(false).color(0xFF0000));
        assertEquals(lamp.smooth(false).hashCode(), PointLight.at(1, 2, 3).smooth(false).color(0xFF0000).hashCode());
        SegmentLight run = SegmentLight.between(0, 0, 0, 4, 0, 0);
        assertNotEquals(run, run.smooth(false));
        assertNotEquals(SpotLight.at(0, 0, 0), SpotLight.at(0, 0, 0).smooth(false));
    }

    @Test
    void aLightSaysNotSmoothOnlyWhenItIsNot() {
        PointLight lamp = PointLight.at(1, 2, 3);
        assertEquals("PointLight[1.0 2.0 3.0, #FFFFFF, intensity 1.0, reach 8.0]", lamp.toString(), "a new light");
        assertEquals("PointLight[1.0 2.0 3.0, #FFFFFF, intensity 1.0, reach 8.0, not smooth]",
            lamp.smooth(false).toString());
        assertFalse(lamp.smooth(false).smooth(true).toString().contains("smooth"));
    }

    @Test
    void aLightHasAllOfItsBlocksLightUntilToldAShareHeldFrom0To1() {
        PointLight lamp = PointLight.at(1.5, 2.5, 3.5).standsInFor(10);
        assertEquals(1F, lamp.standInShare(), "a new light");
        assertEquals(1F, SegmentLight.between(0, 0, 0, 4, 0, 0).standInShare());
        assertEquals(1F, SpotLight.at(0, 0, 0).standInShare());
        PointLight parted = lamp.standInShare(0.125F);
        assertEquals(0.125F, parted.standInShare());
        assertEquals(1F, lamp.standInShare(), "the light it was made from");
        assertEquals(0F, lamp.standInShare(-1F).standInShare(), "held to 0");
        assertEquals(1F, lamp.standInShare(2F).standInShare(), "and to 1");
        assertThrows(IllegalArgumentException.class, () -> lamp.standInShare(Float.NaN));
        assertEquals(0.125F, parted.color(0xFF0000).intensity(0.5F).reach(3).facing(0, 1, 0).standsIn(false)
            .movedTo(4, 5, 6).standsInFor(7).smooth(false).standInShare(), "kept through every other step");
        SegmentLight run = SegmentLight.between(0, 0, 0, 4, 0, 0).colors(0xFF0000, 0x0000FF).standInShare(0.5F);
        assertEquals(0.5F, run.movedTo(1, 1, 1, 2, 2, 2).colors(0x00FF00, 0xFF00FF).standInShare());
        assertEquals(0xFF00FF, run.colors(0x00FF00, 0xFF00FF).standInShare(0.25F).endColor(), "with the run's colors");
        assertEquals(0.5F, SpotLight.at(0, 0, 0).standInShare(0.5F).cone(10, 20).aim(1, 0, 0).standInShare());
    }

    @Test
    void aBoxRunsBetweenTwoCornerBlocksGivenInEitherOrderAndIsMadePastItsLimitsToo() {
        BlockBox box = BlockBox.of(5, 2, -1, 0, 3, -1);
        assertEquals(BlockBox.of(0, 2, -1, 5, 3, -1), box);
        assertEquals(BlockBox.of(0, 2, -1, 5, 3, -1).hashCode(), box.hashCode());
        assertEquals(0, box.minX());
        assertEquals(5, box.maxX());
        assertEquals("0 2 -1 to 5 3 -1", box.toString());
        assertEquals(BlockBox.MAX_SIDE, BlockBox.of(0, 0, 0, BlockBox.MAX_SIDE, 0, 0).maxX(), "a light stands in for"
            + " none of it, which the engine's tests hold");
        assertEquals(Integer.MIN_VALUE, BlockBox.of(Integer.MAX_VALUE, 0, 0, Integer.MIN_VALUE, 0, 0).minX());
    }

    @Test
    void aLightHasNoStandInBoxUntilGivenOneAndKeepsItThroughEveryOtherStep() {
        BlockBox sign = BlockBox.of(0, 0, 0, 3, 1, 0);
        PointLight lamp = PointLight.at(1.5, 0.5, 0.5);
        assertEquals(Optional.empty(), lamp.standInBox());
        PointLight boxed = lamp.standInBox(sign);
        assertEquals(Optional.of(sign), boxed.standInBox());
        assertNotEquals(lamp, boxed);
        assertEquals(boxed, PointLight.at(1.5, 0.5, 0.5).standInBox(BlockBox.of(3, 1, 0, 0, 0, 0)));
        assertEquals(lamp, boxed.standInBox(null));
        assertEquals(Optional.empty(), boxed.standInBox(null).standInBox(), "null clears it");
        assertTrue(boxed.toString().contains("box 0 0 0 to 3 1 0"), boxed.toString());
        assertEquals(Optional.of(sign), boxed.color(0xFF0000).intensity(0.5F).reach(3).standsInFor(7)
            .standInShare(0.5F).smooth(false).movedTo(2.5, 0.5, 0.5).standInBox(), "kept through every other step");
        assertEquals(Optional.of(sign), SegmentLight.between(0, 0, 0, 4, 0, 0).standInBox(sign)
            .colors(0xFF0000, 0x0000FF).standInBox());
        assertEquals(Optional.of(sign), SpotLight.at(0, 0, 0).standInBox(sign).cone(10, 20).aim(1, 0, 0)
            .standInBox());
    }

    @Test
    void lightsApartOnlyInTheirShareAreUnequalAndSaySo() {
        PointLight lamp = PointLight.at(1, 2, 3).standsInFor(10);
        assertNotEquals(lamp, lamp.standInShare(0.5F), "the share is part of the light's value");
        assertNotEquals(lamp.hashCode(), lamp.standInShare(0.5F).hashCode());
        assertEquals(lamp, lamp.standInShare(0.5F).standInShare(1F));
        assertEquals(lamp.standInShare(0.5F).hashCode(), PointLight.at(1, 2, 3).standInShare(0.5F).standsInFor(10)
            .hashCode());
        SegmentLight run = SegmentLight.between(0, 0, 0, 4, 0, 0);
        assertNotEquals(run, run.standInShare(0.5F));
        assertNotEquals(SpotLight.at(0, 0, 0), SpotLight.at(0, 0, 0).standInShare(0.5F));
        assertFalse(lamp.toString().contains("share"), "a whole share goes unsaid");
        assertTrue(lamp.standInShare(0.5F).toString().endsWith(", standing in, share 0.5]"));
    }

    @Test
    void aLightCountsAsOneUntilToldMoreHeldFromOneToTheMost() {
        PointLight lamp = PointLight.at(1.5, 2.5, 3.5);
        assertEquals(1F, lamp.countsAs(), "a new light");
        assertEquals(1F, SegmentLight.between(0, 0, 0, 4, 0, 0).countsAs());
        assertEquals(1F, SpotLight.at(0, 0, 0).countsAs());
        PointLight merged = lamp.countsAs(4F);
        assertEquals(4F, merged.countsAs());
        assertEquals(1F, lamp.countsAs(), "the light it was made from");
        assertEquals(1F, lamp.countsAs(0.5F).countsAs(), "held to 1");
        assertEquals(1F, lamp.countsAs(-1e9F).countsAs());
        assertEquals(Light.MAX_COUNT, lamp.countsAs(1e9F).countsAs(), "and to the most");
        assertThrows(IllegalArgumentException.class, () -> lamp.countsAs(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> lamp.countsAs(Float.POSITIVE_INFINITY));
    }

    @Test
    void eachKindCountsAsMoreAsItsOwnKindKeepingEveryOtherValue() {
        BlockBox sign = BlockBox.of(0, 0, 0, 3, 1, 0);
        PointLight lamp = PointLight.at(1, 2, 3).color(0xFF0000).intensity(0.5F).reach(3).facing(0, 1, 0)
            .standsInFor(7).standInShare(0.5F).standInBox(sign).smooth(false);
        PointLight countedLamp = lamp.countsAs(4F);
        assertEquals(lamp, countedLamp.countsAs(1F), "every other value kept");
        assertEquals(4F, countedLamp.color(0x00FF00).intensity(0.25F).reach(5).facing(1, 0, 0).standsIn(false)
            .movedTo(4, 5, 6).standsInFor(9).standInShare(0.25F).standInBox(null).smooth(true).countsAs(),
            "kept through every other step");
        SegmentLight run = SegmentLight.between(0, 0, 0, 4, 0, 0).colors(0xFF0000, 0x0000FF).standInShare(0.5F);
        SegmentLight countedRun = run.countsAs(4F);
        assertEquals(run, countedRun.countsAs(1F));
        assertEquals(4F, countedRun.movedTo(1, 1, 1, 2, 2, 2).colors(0x00FF00, 0xFF00FF).countsAs());
        SpotLight spot = SpotLight.at(0, 0, 0).cone(10, 20).aim(1, 0, 0).intensity(0.5F);
        SpotLight countedSpot = spot.countsAs(4F);
        assertEquals(spot, countedSpot.countsAs(1F));
        assertEquals(4F, countedSpot.cone(5, 15).aim(0, 1, 0).countsAs());
    }

    @Test
    void lightsApartOnlyInTheirCountAreUnequalAndSaySo() {
        PointLight lamp = PointLight.at(1, 2, 3);
        assertNotEquals(lamp, lamp.countsAs(4F), "the count is part of the light's value");
        assertNotEquals(lamp.hashCode(), lamp.countsAs(4F).hashCode());
        assertEquals(lamp, lamp.countsAs(4F).countsAs(1F));
        assertEquals(lamp.countsAs(4F).hashCode(), PointLight.at(1, 2, 3).countsAs(4F).hashCode());
        SegmentLight run = SegmentLight.between(0, 0, 0, 4, 0, 0);
        assertNotEquals(run, run.countsAs(2F));
        assertNotEquals(SpotLight.at(0, 0, 0), SpotLight.at(0, 0, 0).countsAs(2F));
        assertFalse(lamp.toString().contains("counts as"), "a count of 1 goes unsaid");
        assertTrue(lamp.countsAs(4F).toString().endsWith(", counts as 4.0]"), lamp.countsAs(4F).toString());
    }

    @Test
    void aSegmentsColorRunsFromOneEndToTheOtherOnlyOnceTold() {
        SegmentLight run = SegmentLight.between(0, 0, 0, 4, 0, 0);
        assertEquals(0xFFFFFF, run.color());
        assertEquals(0xFFFFFF, run.endColor(), "white at both ends to start");
        SegmentLight running = run.colors(0xFF0000, 0x0000FF);
        assertEquals(0xFF0000, running.color());
        assertEquals(0x0000FF, running.endColor());
        assertEquals(0xFF0000, running.color(), "its one color, for code reading one, is its first end's");
        assertEquals(0xFFFFFF, run.endColor(), "the light it was made from");
        SegmentLight one = running.color(0x00FF00);
        assertEquals(0x00FF00, one.color());
        assertEquals(0x00FF00, one.endColor(), "one color sets both ends");
        assertEquals(0x0000FF, running.intensity(0.5F).reach(3).facing(0, 1, 0).standsIn(true)
            .movedTo(1, 1, 1, 2, 2, 2).endColor(), "kept through every other step");
    }

    @Test
    void aRunningColorsAlphasAreDropped() {
        SegmentLight running = SegmentLight.between(0, 0, 0, 4, 0, 0).colors(0x80FF0000, 0xFF0000FF);
        assertEquals(0xFF0000, running.color());
        assertEquals(0x0000FF, running.endColor());
        assertEquals(0x00FF00, SegmentLight.between(0, 0, 0, 4, 0, 0).color(0xFF00FF00).endColor());
    }

    @Test
    void segmentsAreEqualOnlyWhenBothEndsColorsAre() {
        SegmentLight run = SegmentLight.between(0, 0, 0, 4, 0, 0);
        assertEquals(run.colors(0xFF0000, 0x0000FF), run.colors(0xFF0000, 0x0000FF));
        assertEquals(run.colors(0xFF0000, 0x0000FF).hashCode(), run.colors(0xFF0000, 0x0000FF).hashCode());
        assertNotEquals(run.colors(0xFF0000, 0x0000FF), run.colors(0xFF0000, 0x0000FE), "the second end alone");
        assertNotEquals(run.colors(0xFF0000, 0x0000FF).hashCode(), run.colors(0xFF0000, 0x0000FE).hashCode());
        assertNotEquals(run.colors(0xFF0000, 0x0000FF), run.colors(0xFE0000, 0x0000FF), "the first end alone");
        assertEquals(run.color(0x123456), run.colors(0x123456, 0x123456), "one color is both ends the same");
    }

    @Test
    void aSegmentNamesBothColorsOnlyWhereItsColorRuns() {
        SegmentLight run = SegmentLight.between(0, 0, 0, 4, 0, 0);
        assertEquals("SegmentLight[0.0 0.0 0.0 to 4.0 0.0 0.0, #FF0000 to #0000FF, intensity 1.0, reach 8.0]",
            run.colors(0xFF0000, 0x0000FF).toString());
        assertEquals("SegmentLight[0.0 0.0 0.0 to 4.0 0.0 0.0, #FF0000, intensity 1.0, reach 8.0]",
            run.color(0xFF0000).toString());
    }

    @Test
    void aLightStandsInForBlocksOfALightLevelReachingAsFarAsTheirLight() {
        PointLight lamp = PointLight.at(1.5, 2.5, 3.5).color(0x60C8FF);
        assertEquals(lamp.reach(14).standsIn(true), lamp.standsInFor(14));
        assertEquals(1F, lamp.standsInFor(1).reach());
        assertEquals(15F, lamp.standsInFor(15).reach());
        SegmentLight strip = SegmentLight.between(0, 0, 0, 4, 0, 0).colors(0xFF0000, 0x0000FF);
        assertEquals(strip.reach(12).standsIn(true), strip.standsInFor(12), "keeping its colors");
        SpotLight spot = SpotLight.at(0, 0, 0).cone(10, 20);
        assertEquals(spot.reach(9).standsIn(true), spot.standsInFor(9), "keeping its cone");
    }

    @Test
    void aLevelAboveFifteenIsHeldAtItAndNoneOrBelowReachesNowhere() {
        PointLight lamp = PointLight.at(0, 0, 0);
        assertEquals(lamp.standsInFor(15), lamp.standsInFor(16));
        assertEquals(lamp.reach(0).standsIn(true), lamp.standsInFor(0));
        assertEquals(0F, SegmentLight.between(0, 0, 0, 1, 0, 0).standsInFor(-1).reach());
        assertEquals(15F, SpotLight.at(0, 0, 0).standsInFor(Integer.MAX_VALUE).reach());
    }

    @Test
    void theLastOfReachAndStandsInForWins() {
        PointLight lamp = PointLight.at(0, 0, 0);
        assertEquals(6F, lamp.standsInFor(14).reach(6).reach(), "reach after it changes the level's reach");
        assertEquals(14F, lamp.reach(6).standsInFor(14).reach(), "and the level's replaces a reach before it");
    }
}
