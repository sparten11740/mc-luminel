package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.testkit.TestLuminel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A group's lights set by where they lie, as the API hands them over: each keyed by {@link LightKey#at}, lights lying
 * alike told apart by their order, a null list or light refused changing nothing, an empty list clearing, and a light
 * let go continued by place where another group gives it from other corners and the other way round.
 */
@Tag("startsApi")
class PlaceKeyedSetTest {
    private static final SegmentLight STRIP = SegmentLight.between(4, 64.05, 0.5, 9, 64.05, 0.5)
        .colours(0xFF3030, 0x3030FF).facing(0, 1, 0);
    private static final PointLight LAMP = PointLight.at(0.5, 64.5, 0.5).colour(0xFFAA33);

    private TestLuminel luminel;

    @BeforeEach
    void start() {
        luminel = TestLuminel.start();
    }

    @Test
    void eachLightIsKeptByWhereItLies() {
        LightGroup group = LuminelApi.owner("mymod").group();
        group.setByPlace(List.of(STRIP, LAMP));
        assertEquals(Map.of(LightKey.at(STRIP), STRIP, LightKey.at(LAMP), LAMP), luminel.keyedLights(group));
        assertEquals(1F, group.shownFor(LightKey.at(STRIP)));
        assertEquals(List.of("set 2 lights by key"), luminel.calls());
        group.setByPlace(List.of());
        assertEquals(Map.of(), luminel.keyedLights(group), "an empty list clears");
    }

    @Test
    void lightsLyingAlikeAreToldApartByTheirOrder() {
        LightGroup group = LuminelApi.owner("mymod").group();
        PointLight dimmer = LAMP.intensity(0.5F);
        group.setByPlace(List.of(LAMP, STRIP, dimmer));
        Map<Object, Light> kept = luminel.keyedLights(group);
        assertEquals(3, kept.size(), "both kept: " + kept);
        assertEquals(LAMP, kept.get(LightKey.at(LAMP)), "the first by LightKey.at");
        assertTrue(kept.containsValue(dimmer));
    }

    @Test
    void aNullListOrLightIsRefusedChangingNothing() {
        LightGroup group = LuminelApi.owner("mymod").group();
        group.setByPlace(List.of(LAMP));
        assertThrows(NullPointerException.class, () -> group.setByPlace(null));
        assertThrows(NullPointerException.class, () -> group.setByPlace(Arrays.asList(STRIP, null)));
        assertEquals(Map.of(LightKey.at(LAMP), LAMP), luminel.keyedLights(group));
        assertEquals(List.of("set 1 lights by key"), luminel.calls());
    }

    @Test
    void aLightLetGoIsContinuedByPlaceFromOtherCornersAndTheOtherWayRound() {
        LightOwner owner = LuminelApi.owner("mymod");
        LightGroup from = owner.group().shareKeys(true);
        LightGroup to = owner.group().shareKeys(true);
        from.setByPlace(List.of(STRIP));
        luminel.shownFor(from, LightKey.at(STRIP), 0.75F);
        from.setByPlace(List.of());
        SegmentLight fromOtherCorner = SegmentLight.between((5 + 4.1) - 0.1, 64.05, 0.5, (3 + 1.1) - 0.1, 64.05, 0.5)
            .colours(0x3030FF, 0xFF3030).facing(0, 1, 0);
        to.setByPlace(new ArrayList<>(List.of(fromOtherCorner)));
        assertTrue(to.continued(LightKey.at(fromOtherCorner)));
        assertEquals(0.75F, to.shownFor(LightKey.at(STRIP)), "the same light, at its fade");
    }
}
