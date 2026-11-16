package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Lights as values: built fluently, each step a new light, and checked as they are built, so that a position not
 * finite, a reach not above zero or a facing of no direction is refused, a reach beyond 32 blocks is cut, an intensity
 * is held from 0 to 1 and a colour's alpha is dropped; a spot light aimed straight down in its default cone until told
 * otherwise, its aim its facing, and a cone out of range or wider within than without refused.
 */
class LightValuesTest {
    /** How close two numbers must be to count as the same. */
    private static final double CLOSE = 1e-12;

    @Test
    void aPointLightIsBuiltFluentlyAndEachStepGivesANewLight() {
        PointLight white = PointLight.at(1, 2, 3);
        PointLight amber = white.colour(0xFFAA33).intensity(0.8F).reach(9);
        assertEquals(Light.DEFAULT_COLOUR, white.colour());
        assertEquals(Light.DEFAULT_INTENSITY, white.intensity());
        assertEquals(Light.DEFAULT_REACH, white.reach());
        assertEquals(0xFFAA33, amber.colour());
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
    void aReachNotAboveZeroIsRefused() {
        PointLight light = PointLight.at(0, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> light.reach(0));
        assertThrows(IllegalArgumentException.class, () -> light.reach(-1));
        assertThrows(IllegalArgumentException.class, () -> light.reach(Float.NaN));
    }

    @Test
    void aReachBeyondThirtyTwoBlocksIsCutToIt() {
        assertEquals(Light.MAX_REACH, PointLight.at(0, 0, 0).reach(100).reach());
        assertEquals(32F, SegmentLight.between(0, 0, 0, 1, 0, 0).reach(Float.POSITIVE_INFINITY).reach());
    }

    @Test
    void anIntensityIsHeldFromZeroToOneAndNaNIsRefused() {
        PointLight light = PointLight.at(0, 0, 0);
        assertEquals(1F, light.intensity(2).intensity());
        assertEquals(0F, light.intensity(-1).intensity());
        assertThrows(IllegalArgumentException.class, () -> light.intensity(Float.NaN));
    }

    @Test
    void aColoursAlphaIsDropped() {
        assertEquals(0x102030, PointLight.at(0, 0, 0).colour(0xFF102030).colour());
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
    void aFacingOfNoDirectionIsRefused() {
        PointLight light = PointLight.at(0, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> light.facing(0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> light.facing(Double.NaN, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> light.facing(Double.POSITIVE_INFINITY, 0, 0));
    }

    @Test
    void lightsAreEqualWhenEverythingAboutThemIs() {
        assertEquals(PointLight.at(1, 2, 3).colour(0xFF0000), PointLight.at(1, 2, 3).colour(0xFF0000));
        assertEquals(PointLight.at(1, 2, 3).hashCode(), PointLight.at(1, 2, 3).hashCode());
        assertNotEquals(PointLight.at(1, 2, 3), PointLight.at(1, 2, 3).intensity(0.5F));
        assertNotEquals(PointLight.at(1, 2, 3), SegmentLight.between(1, 2, 3, 1, 2, 3));
        assertEquals(SegmentLight.between(0, 0, 0, 4, 0, 0).facing(0, 1, 0),
            SegmentLight.between(0, 0, 0, 4, 0, 0).facing(0, 3, 0));
    }

    @Test
    void aSpotLightIsAimedStraightDownInItsDefaultConeUntilToldOtherwise() {
        SpotLight spot = SpotLight.at(1, 2, 3);
        assertTrue(spot.hasFacing());
        assertEquals(-1, spot.facingY(), CLOSE);
        assertEquals(SpotLight.DEFAULT_INNER_ANGLE, spot.innerAngle());
        assertEquals(SpotLight.DEFAULT_OUTER_ANGLE, spot.outerAngle());
        assertEquals(Light.DEFAULT_COLOUR, spot.colour());
        assertEquals(Light.DEFAULT_REACH, spot.reach());
    }

    @Test
    void aSpotLightIsBuiltFluentlyItsAimMadeUnitLengthAndReadBackAsItsFacing() {
        SpotLight searchlight = SpotLight.at(1, 2, 3).aim(3, 0, 4).cone(5, 12.5F).colour(0xFFF4E0).reach(24);
        assertEquals(0.6, searchlight.facingX(), CLOSE);
        assertEquals(0.8, searchlight.facingZ(), CLOSE);
        assertEquals(5F, searchlight.innerAngle());
        assertEquals(12.5F, searchlight.outerAngle());
        assertEquals(24F, searchlight.reach());
        SpotLight moved = searchlight.movedTo(4, 5, 6).intensity(0.5F);
        assertEquals(5, moved.y());
        assertEquals(12.5F, moved.outerAngle(), "moving and dimming keep the cone");
        assertEquals(0.8, moved.facingZ(), CLOSE, "and the aim");
        assertEquals(searchlight.aim(0, 1, 0), searchlight.facing(0, 2, 0), "aiming is facing");
    }

    @Test
    void aSpotLightsAimOfNoDirectionIsRefused() {
        SpotLight spot = SpotLight.at(0, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> spot.aim(0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> spot.aim(Double.NaN, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> SpotLight.at(Double.NaN, 0, 0));
    }

    @Test
    void aConeOutOfRangeOrWiderWithinThanWithoutIsRefused() {
        SpotLight spot = SpotLight.at(0, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> spot.cone(0, 0), "an outer cone of nothing");
        assertThrows(IllegalArgumentException.class, () -> spot.cone(10, 91), "past a right angle");
        assertThrows(IllegalArgumentException.class, () -> spot.cone(-1, 30), "an inner cone below nothing");
        assertThrows(IllegalArgumentException.class, () -> spot.cone(40, 30), "wider within than without");
        assertThrows(IllegalArgumentException.class, () -> spot.cone(Float.NaN, 30));
        assertThrows(IllegalArgumentException.class, () -> spot.cone(10, Float.NaN));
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
    void aBlockLightLevelReachesOneBlockALevel() {
        assertEquals(1F, Light.reachOfLevel(1));
        assertEquals(14F, Light.reachOfLevel(14));
        assertEquals(15F, Light.reachOfLevel(15));
    }

    @Test
    void aBlockLightLevelOutsideOneToFifteenIsRefusedSayingHowALampIsSwitchedOff() {
        IllegalArgumentException off = assertThrows(IllegalArgumentException.class, () -> Light.reachOfLevel(0));
        assertTrue(off.getMessage().contains("set(List.of())"), off.getMessage());
        assertThrows(IllegalArgumentException.class, () -> Light.reachOfLevel(16));
    }

    @Test
    void aLightStandsInForItsBlocksGameLightOnlyOnceTold() {
        PointLight lamp = PointLight.at(1.5, 2.5, 3.5).colour(0x60C8FF);
        assertFalse(lamp.standsIn(), "a new light");
        PointLight standing = lamp.standingIn(true);
        assertTrue(standing.standsIn());
        assertFalse(lamp.standsIn(), "the light it was made from");
        assertNotEquals(lamp, standing, "standing in is part of the light's value");
        assertEquals(standing, lamp.reach(8).standingIn(true), "and of nothing else");
        assertEquals(lamp, standing.standingIn(false));
        assertTrue(standing.colour(0xFF0000).intensity(0.5F).reach(3).facing(0, 1, 0).movedTo(4, 5, 6).standsIn(),
            "kept through every other step");
        assertTrue(standing.toString().contains("standing in"), standing.toString());
        assertTrue(SegmentLight.between(0, 0, 0, 4, 0, 0).standingIn(true).standsIn());
        assertTrue(SpotLight.at(0, 0, 0).standingIn(true).cone(10, 20).aim(1, 0, 0).standsIn());
    }
}
