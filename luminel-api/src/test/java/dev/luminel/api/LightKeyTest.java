package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Where a light lies, as a key: alike for ends worked out from different corners, a segment either way round and a
 * facing of any length; apart for another kind, facing or 64th of a block; blind to a spot's aim and every light's
 * value; worked out once a light; and said in blocks. A list keyed by place keeps every light in the list's order,
 * lights lying alike told apart by their order.
 */
class LightKeyTest {
    /** A corner 20 million blocks out, as Sable's plots lie, where a double's last bit is 2^-28 of a block. */
    private static final double FAR = 2e7;

    @Test
    void endsWorkedOutFromDifferentCornersKeyAlike() {
        double fromFirst = (FAR + 0.1) + 0.1;
        double fromSecond = FAR + 0.2;
        double endFromFirst = (FAR + 4.1) + 0.3;
        double endFromSecond = FAR + 4.4;
        assertNotEquals(fromFirst, fromSecond, "the ends differ in their last bits");
        assertNotEquals(endFromFirst, endFromSecond);
        SegmentLight first = SegmentLight.between(fromFirst, 64.05, 0.5, endFromFirst, 64.05, 0.5).facing(0, 1, 0);
        SegmentLight second = SegmentLight.between(fromSecond, 64.05, 0.5, endFromSecond, 64.05, 0.5).facing(0, 1, 0);
        assertEquals(LightKey.at(first), LightKey.at(second));
        assertEquals(LightKey.at(first).hashCode(), LightKey.at(second).hashCode());
    }

    @Test
    void aSegmentEitherWayRoundKeysAlike() {
        SegmentLight forward = SegmentLight.between(1, 64, 2, 6, 64, 2).colors(0xFF0000, 0x0000FF);
        SegmentLight back = SegmentLight.between(6, 64, 2, 1, 64, 2).colors(0x0000FF, 0xFF0000);
        assertEquals(LightKey.at(forward), LightKey.at(back));
        SegmentLight upward = SegmentLight.between(1, 64, 2, 1, 66, 2);
        assertEquals(LightKey.at(upward), LightKey.at(SegmentLight.between(1, 66, 2, 1, 64, 2)), "ordered by y");
    }

    @Test
    void aFacingOfAnyLengthKeysAsItsDirection() {
        PointLight lamp = PointLight.at(0.5, 64.5, 0.5);
        assertEquals(LightKey.at(lamp.facing(0, 1, 0)), LightKey.at(lamp.facing(0, 2, 0)));
        assertEquals(LightKey.at(lamp.facing(1, 1, 0)), LightKey.at(lamp.facing(5, 5, 0)));
        SegmentLight strip = SegmentLight.between(0, 64, 0, 4, 64, 0);
        assertEquals(LightKey.at(strip.facing(0, 0, -0.25)), LightKey.at(strip.facing(0, 0, -3)));
    }

    @Test
    void lightsApartInKindFacingOrA64thKeyApart() {
        PointLight lamp = PointLight.at(0.5, 64.5, 0.5);
        assertNotEquals(LightKey.at(lamp), LightKey.at(SpotLight.at(0.5, 64.5, 0.5)), "a point and a spot");
        assertNotEquals(LightKey.at(lamp), LightKey.at(SegmentLight.between(0.5, 64.5, 0.5, 0.5, 64.5, 0.5)),
            "a point and a segment whose ends meet");
        assertNotEquals(LightKey.at(lamp.facing(0, 1, 0)), LightKey.at(lamp.facing(0, -1, 0)), "a panel's two sides");
        assertNotEquals(LightKey.at(lamp), LightKey.at(lamp.facing(0, 1, 0)), "facing every way or one");
        assertNotEquals(LightKey.at(lamp), LightKey.at(lamp.movedTo(0.5 + 1.0 / 64, 64.5, 0.5)), "a 64th apart");
        assertEquals(LightKey.at(lamp), LightKey.at(lamp.movedTo(0.5 + 1.0 / 256, 64.5, 0.5)), "a 256th apart");
    }

    @Test
    void aSpotKeysByItsPlaceAloneAndNoLightByItsValue() {
        SpotLight spot = SpotLight.at(3.5, 70, 3.5);
        assertEquals(LightKey.at(spot), LightKey.at(spot.aim(1, 0, 0).cone(5, 10)), "a spot turning keeps its key");
        PointLight lamp = PointLight.at(0.5, 64.5, 0.5);
        assertEquals(LightKey.at(lamp), LightKey.at(lamp.color(0x123456).intensity(0.2F).reach(3)
            .standsInFor(7).smooth(false).standInShare(0.5F).countsAs(4F)));
    }

    @Test
    void aKeyIsWorkedOutOnceALightAndRefusesNone() {
        PointLight lamp = PointLight.at(0.5, 64.5, 0.5);
        assertSame(LightKey.at(lamp), LightKey.at(lamp));
        assertThrows(NullPointerException.class, () -> LightKey.at(null));
    }

    @Test
    void placesPastAnIntsStepsKeyAtTheEdgeWithoutFailing() {
        assertEquals(LightKey.at(PointLight.at(1e12, 0, 0)), LightKey.at(PointLight.at(1e300, 0, 0)));
        assertNotEquals(LightKey.at(PointLight.at(1e12, 0, 0)), LightKey.at(PointLight.at(-1e12, 0, 0)));
    }

    @Test
    void aKeySaysWhereItLiesInBlocks() {
        assertEquals("LightKey[segment 4.5 64.046875 0.5 to 9.5 64.046875 0.5, facing 0 1 0]",
            LightKey.at(SegmentLight.between(9.5, 64.05, 0.5, 4.5, 64.05, 0.5).facing(0, 1, 0)).toString());
        assertEquals("LightKey[spot -3 70 0.25]", LightKey.at(SpotLight.at(-3, 70, 0.25)).toString());
        assertEquals("LightKey[point 1 2 3, facing 0.703125 0.703125 0]",
            LightKey.at(PointLight.at(1, 2, 3).facing(1, 1, 0)).toString());
        assertEquals(Set.of("LightKey[point 1 2 3]", "LightKey[point 1 2 3, alike 1]"),
            LightKey.byPlace(List.of(PointLight.at(1, 2, 3), PointLight.at(1, 2, 3))).keySet().stream()
                .map(LightKey::toString).collect(Collectors.toSet()));
    }

    @Test
    void aListByPlaceKeepsEveryLightAndTellsThoseLyingAlikeApartByOrder() {
        PointLight first = PointLight.at(1, 2, 3).color(0xFF0000);
        PointLight second = PointLight.at(1, 2, 3).color(0x00FF00);
        PointLight apart = PointLight.at(5, 2, 3);
        Map<LightKey, Light> byPlace = LightKey.byPlace(List.of(first, apart, second));
        assertEquals(3, byPlace.size(), "the two lying alike both kept");
        assertEquals(first, byPlace.get(LightKey.at(first)), "the first in the list keeps the plain key");
        assertEquals(apart, byPlace.get(LightKey.at(apart)));
        assertEquals(Map.of(LightKey.at(first), second, LightKey.at(apart), apart),
            Map.of(LightKey.at(second), LightKey.byPlace(List.of(second, first)).get(LightKey.at(second)),
                LightKey.at(apart), apart), "the order alone tells them apart");
        assertThrows(UnsupportedOperationException.class, () -> byPlace.clear(), "read only");
        assertThrows(NullPointerException.class, () -> LightKey.byPlace(Arrays.asList(first, null)));
        assertEquals(Map.of(), LightKey.byPlace(List.of()));
    }

    @Test
    void aListByPlaceIteratesInTheListsOrder() {
        List<Light> lights = IntStream.range(0, 64).mapToObj(at -> (Light) PointLight.at(63 - at, at % 3, 0))
            .collect(Collectors.toCollection(ArrayList::new));
        lights.add(lights.get(5));
        Map<LightKey, Light> byPlace = LightKey.byPlace(lights);
        assertEquals(lights, List.copyOf(byPlace.values()));
        assertEquals(LightKey.at(lights.get(5)), List.copyOf(byPlace.keySet()).get(5));
        assertNotEquals(LightKey.at(lights.get(5)), List.copyOf(byPlace.keySet()).get(64), "the one alike, last");
    }
}
