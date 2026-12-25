package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.engine.StatusBuilder;
import java.util.HashSet;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The status as a value a mod reads: built only on Luminel's side, its kinds copied, its most lights unknown until a
 * frame says and while nothing draws, and statuses equal when everything they say is.
 */
class StatusTest {
    @Test
    void nothingIsDrawnAndTheMostLightsAreUnknownUntilTheBuilderSaysOtherwise() {
        LightStatus none = new StatusBuilder().build();
        assertEquals("none", none.backend());
        assertFalse(none.drawing());
        assertEquals(OptionalInt.empty(), none.maxLights());
        assertEquals(Set.of(), none.kinds());
        assertFalse(none.shaderPack());
        assertFalse(none.shadows());
        assertFalse(none.standIns());
        assertFalse(none.afterLights());
        assertFalse(none.keepsFullBright());
        assertFalse(none.spotMasks());
        assertFalse(none.haze());
        assertEquals(LightStatus.NONE, none);
    }

    @Test
    void theStatusSaysWhatItWasBuiltWith() {
        LightStatus depth = new StatusBuilder().backend("depth").drawing(true).maxLights(256)
            .kinds(Set.of(PointLight.class)).shaderPack(true).shadows(true).standIns(true).afterLights(true)
            .keepsFullBright(true).spotMasks(true).haze(true).build();
        assertEquals("depth", depth.backend());
        assertTrue(depth.drawing());
        assertEquals(OptionalInt.of(256), depth.maxLights());
        assertEquals(Set.of(PointLight.class), depth.kinds());
        assertTrue(depth.shaderPack());
        assertTrue(depth.shadows());
        assertTrue(depth.standIns());
        assertTrue(depth.afterLights());
        assertTrue(depth.keepsFullBright());
        assertTrue(depth.spotMasks());
        assertTrue(depth.haze());
        assertTrue(depth.toString().endsWith(", keeps full-bright, spot masks, haze]"), depth.toString());
    }

    @Test
    void theKindsAreCopied() {
        Set<Class<? extends Light>> kinds = new HashSet<>(Set.of(PointLight.class));
        LightStatus status = new StatusBuilder().kinds(kinds).build();
        kinds.add(SegmentLight.class);
        assertEquals(Set.of(PointLight.class), status.kinds());
        assertTrue(status.draws(PointLight.class));
        assertFalse(status.draws(SegmentLight.class));
    }

    @Test
    void theMostLightsAreEmptyWhileNothingDraws() {
        LightStatus off = new StatusBuilder().backend("depth").maxLights(256).build();
        assertEquals(OptionalInt.empty(), off.maxLights());
        assertEquals(new StatusBuilder().backend("depth").build(), off, "the cap given counts for nothing");
        assertEquals(OptionalInt.of(256), new StatusBuilder().drawing(true).maxLights(256).build().maxLights());
    }

    @Test
    void fewerThanNoLightsAreHeldAtNoneAndNoBackendIsRefused() {
        assertEquals(OptionalInt.of(0), new StatusBuilder().drawing(true).maxLights(-1).build().maxLights());
        assertThrows(NullPointerException.class, () -> new StatusBuilder().backend(null));
        assertThrows(NullPointerException.class, () -> new StatusBuilder().kinds(null));
    }

    @Test
    void statusesAreEqualWhenEverythingTheySayIs() {
        LightStatus shadowed = new StatusBuilder().backend("depth").shadows(true).build();
        assertEquals(shadowed, new StatusBuilder().shadows(true).backend("depth").build());
        assertEquals(shadowed.hashCode(), new StatusBuilder().shadows(true).backend("depth").build().hashCode());
        assertNotEquals(shadowed, new StatusBuilder().backend("depth").build());
        assertNotEquals(shadowed, new StatusBuilder().backend("depth").shadows(true).spotMasks(true).build());
        assertNotEquals(shadowed, new StatusBuilder().backend("depth").shadows(true).haze(true).build());
        LightStatus drawn = new StatusBuilder().backend("depth").drawing(true).build();
        assertNotEquals(drawn, new StatusBuilder().backend("depth").drawing(true).maxLights(0).build());
        assertNotEquals(shadowed, new StatusBuilder().backend("depth").shadows(true).keepsFullBright(true).build());
    }
}
