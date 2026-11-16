package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The status as a value: each wither gives a new status, or the same one when it changes nothing; kinds are copied,
 * bad input is refused, and statuses are equal when everything they say is.
 */
class StatusTest {
    @Test
    void nothingIsDrawnUntilAWitherSaysOtherwise() {
        LightStatus none = LightStatus.none();
        assertEquals("none", none.backend());
        assertFalse(none.drawing());
        assertEquals(0, none.maxLights());
        assertEquals(Set.of(), none.kinds());
        assertFalse(none.shaderPack());
        assertFalse(none.shadows());
        assertFalse(none.standIns());
        assertFalse(none.afterLights());
    }

    @Test
    void eachWitherGivesANewStatusAndLeavesTheOneItWasAskedOfAsItWas() {
        LightStatus none = LightStatus.none();
        LightStatus depth = none.backend("depth").drawing(true).maxLights(256).kinds(Set.of(PointLight.class))
            .shaderPack(true).shadows(true).standIns(true).afterLights(true);
        assertEquals("depth", depth.backend());
        assertTrue(depth.drawing());
        assertEquals(256, depth.maxLights());
        assertEquals(Set.of(PointLight.class), depth.kinds());
        assertTrue(depth.shaderPack());
        assertTrue(depth.shadows());
        assertTrue(depth.standIns());
        assertTrue(depth.afterLights());
        assertEquals("none", none.backend());
        assertFalse(none.drawing());
        assertEquals(0, none.maxLights());
        assertEquals(Set.of(), none.kinds());
        assertFalse(none.shaderPack());
        assertFalse(none.shadows());
    }

    @Test
    void aWitherChangingNothingGivesTheSameStatusBack() {
        LightStatus depth = LightStatus.none().backend("depth").kinds(Set.of(PointLight.class));
        assertSame(depth, depth.backend("depth").drawing(false).maxLights(0).kinds(Set.of(PointLight.class))
            .shaderPack(false).shadows(false).standIns(false).afterLights(false));
    }

    @Test
    void theKindsAreCopied() {
        Set<Class<? extends Light>> kinds = new HashSet<>(Set.of(PointLight.class));
        LightStatus status = LightStatus.none().kinds(kinds);
        kinds.add(SegmentLight.class);
        assertEquals(Set.of(PointLight.class), status.kinds());
        assertTrue(status.draws(PointLight.class));
        assertFalse(status.draws(SegmentLight.class));
    }

    @Test
    void noBackendAndFewerThanNoLightsAreRefused() {
        assertThrows(NullPointerException.class, () -> LightStatus.none().backend(null));
        assertThrows(IllegalArgumentException.class, () -> LightStatus.none().maxLights(-1));
        assertThrows(NullPointerException.class, () -> LightStatus.none().kinds(null));
    }

    @Test
    void statusesAreEqualWhenEverythingTheySayIs() {
        LightStatus shadowed = LightStatus.none().backend("depth").shadows(true);
        assertEquals(shadowed, LightStatus.none().shadows(true).backend("depth"));
        assertEquals(shadowed.hashCode(), LightStatus.none().shadows(true).backend("depth").hashCode());
        assertNotEquals(shadowed, shadowed.shadows(false));
        assertNotEquals(shadowed, shadowed.shaderPack(true));
    }
}
