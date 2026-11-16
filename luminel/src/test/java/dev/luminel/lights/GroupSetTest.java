package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.backend.DrawnLight;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A group's lights given all at once: they become exactly those given, matched by position, so a light recoloured or
 * dimmed keeps its place and its fade, only the positions added fade in and those dropped fade out; a handle at a
 * position kept stays live with the new light, one past the end is removed; an empty list clears the group, and a
 * group cleared by its lease takes the lights again as new; a collection given to the deprecated set is matched in the
 * order it gives. A handle gives back the light it draws.
 */
class GroupSetTest {
    /** How close two fades must be to count as the same. */
    private static final float CLOSE = 1e-5F;
    /** Ticks enough for a light to fade fully in or out. */
    private static final int SETTLE_TICKS = 4;

    private LightRegistry registry;
    private LightGroup strip;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        strip = LuminelApi.owner("mymod").group();
    }

    @Test
    void theGroupsLightsBecomeThoseGivenInOrder() {
        strip.set(List.of(PointLight.at(1, 0, 0), PointLight.at(2, 0, 0), PointLight.at(3, 0, 0)));
        assertEquals(3, registry.count());
        strip.set(List.of(PointLight.at(4, 0, 0)));
        assertEquals(1, registry.count());
        assertEquals(Map.of(4.0, 0F), fadesByX(TestEngine.frame(registry, 8, 0F)));
    }

    @Test
    void aLightRecolouredKeepsItsPlaceAndItsFade() {
        strip.set(List.of(PointLight.at(1, 0, 0).colour(0xFF0000), PointLight.at(2, 0, 0)));
        settle();
        strip.set(List.of(PointLight.at(1, 0, 0).colour(0x00FF00).intensity(0.5F), PointLight.at(2, 0, 0)));
        assertEquals(Map.of(1.0, 1F, 2.0, 1F), fadesByX(TestEngine.tickAndFrame(registry, 8)));
        DrawnLight recoloured = TestEngine.frame(registry, 8, 1F).stream().filter(light -> light.x1() == 1)
            .findFirst().orElseThrow();
        assertEquals(0x00FF00, recoloured.colour(), "eased in over the tick");
        assertEquals(0.5F, recoloured.intensity());
    }

    @Test
    void onlyThePositionsAddedFadeInAndThoseDroppedFadeOut() {
        strip.set(List.of(PointLight.at(1, 0, 0), PointLight.at(2, 0, 0)));
        settle();
        strip.set(List.of(PointLight.at(1, 0, 0).colour(0x3366FF), PointLight.at(3, 0, 0), PointLight.at(4, 0, 0)));
        Map<Double, Float> fades = fadesByX(TestEngine.tickAndFrame(registry, 8));
        assertEquals(1F, fades.get(1.0), CLOSE, "kept");
        assertEquals(1F, fades.get(3.0), CLOSE, "the second position moved, kept");
        assertEquals(1F / 3, fades.get(4.0), CLOSE, "added, fading in");
        strip.set(List.of(PointLight.at(1, 0, 0)));
        fades = fadesByX(TestEngine.tickAndFrame(registry, 8));
        assertEquals(1F, fades.get(1.0), CLOSE, "kept");
        assertEquals(2F / 3, fades.get(3.0), CLOSE, "dropped, fading out where it was");
    }

    @Test
    void aHandleAtAPositionKeptStaysLiveWithTheNewLightAndOnePastTheEndIsRemoved() {
        LightHandle first = strip.add(PointLight.at(1, 0, 0));
        LightHandle second = strip.add(PointLight.at(2, 0, 0));
        Light moved = PointLight.at(5, 0, 0).colour(0xFFAA33);
        strip.set(List.of(moved));
        assertFalse(first.removed());
        assertEquals(moved, first.light());
        assertTrue(second.removed());
        assertNull(second.light());
    }

    @Test
    void anEmptyListClearsTheGroup() {
        strip.set(List.of(PointLight.at(1, 0, 0), PointLight.at(2, 0, 0)));
        strip.set(List.of());
        assertEquals(0, registry.count());
    }

    @Test
    void aGroupClearedByItsLeaseTakesTheLightsAgainAsNewWithAWholeLease() {
        LightGroup leased = LuminelApi.owner("mymod").group().lease(2);
        List<Light> lights = List.of(PointLight.at(1, 0, 0), PointLight.at(2, 0, 0));
        leased.set(lights);
        registry.tick();
        registry.tick();
        assertEquals(0, registry.count());
        leased.set(lights);
        assertEquals(2, registry.count());
        registry.tick();
        assertEquals(2, registry.count(), "the lease started over");
    }

    @Test
    void aListHoldingNullIsRefusedChangingNothing() {
        strip.set(List.of(PointLight.at(1, 0, 0)));
        assertThrows(NullPointerException.class, () -> strip.set(Arrays.asList(PointLight.at(2, 0, 0), null)));
        assertThrows(NullPointerException.class, () -> strip.set(null));
        assertEquals(Map.of(1.0, 0F), fadesByX(TestEngine.frame(registry, 8, 0F)));
    }

    @Test
    @SuppressWarnings("removal")
    void aCollectionGivenToTheDeprecatedSetIsMatchedInTheOrderItGives() {
        strip.set(new LinkedHashSet<>(List.of(PointLight.at(3, 0, 0), PointLight.at(1, 0, 0))));
        settle();
        strip.set(List.of(PointLight.at(3, 0, 0)));
        Map<Double, Float> fades = fadesByX(TestEngine.tickAndFrame(registry, 8));
        assertEquals(1F, fades.get(3.0), "the collection's first light kept its place");
        assertTrue(fades.get(1.0) < 1F, "its second fades out");
    }

    @Test
    void aHandleGivesBackTheLightItDrawsAndNothingOnceRemoved() {
        LightHandle lamp = strip.add(PointLight.at(1, 0, 0));
        Light dimmed = PointLight.at(1, 0, 0).intensity(0.25F);
        lamp.set(dimmed);
        assertEquals(dimmed, lamp.light());
        lamp.remove();
        assertNull(lamp.light());
    }

    /** Ticks and draws until every light has faded fully in. */
    private void settle() {
        for (int tick = 0; tick < SETTLE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
    }

    /** Each light drawn's fade, by its x. */
    private static Map<Double, Float> fadesByX(List<? extends DrawnLight> drawn) {
        Map<Double, Float> fades = new TreeMap<>();
        drawn.forEach(light -> fades.put(light.x1(), light.fade()));
        return fades;
    }
}
