package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Lights as values: built fluently, each step a new light, and checked as they are built, so that a position not
 * finite, a reach not above zero or a facing of no direction is refused, a reach beyond 32 blocks is cut, an intensity
 * is held from 0 to 1 and a colour's alpha is dropped; and the status as a value, saying no shadows unless told.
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
    void aStatusSaysWhetherShadowsAreDrawnAndWithoutSayingSaysNot() {
        Set<Class<? extends Light>> kinds = Set.of(PointLight.class);
        LightStatus shadowed = LightStatus.of("depth", true, 256, kinds, false, true);
        assertTrue(shadowed.shadows());
        assertFalse(LightStatus.of("depth", true, 256, kinds, false).shadows());
        assertEquals(LightStatus.of("depth", true, 256, kinds, false, false), LightStatus.of("depth", true, 256, kinds,
            false));
        assertNotEquals(shadowed, LightStatus.of("depth", true, 256, kinds, false));
    }

    @Test
    void aBlockLightLevelReachesOneBlockALevel() {
        assertEquals(1F, Light.reachOfLevel(1));
        assertEquals(14F, Light.reachOfLevel(14));
        assertEquals(15F, Light.reachOfLevel(15));
    }

    @Test
    void aBlockLightLevelOutsideOneToFifteenIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> Light.reachOfLevel(0));
        assertThrows(IllegalArgumentException.class, () -> Light.reachOfLevel(16));
    }
}
