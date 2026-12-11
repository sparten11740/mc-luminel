package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.testkit.TestLuminel;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A keyed group's lights set by key, as the API hands them over: kept before Luminel starts, the last map of each group
 * and within the bound; a null map, key or light refused, changing nothing; the map copied; an empty one clearing;
 * whether a key's light is shown and continued answered by key; and sharing keys handed over as a setting.
 */
@Tag("startsApi")
class KeyedSetTest {
    private static final PointLight LAMP = PointLight.at(0.5, 64.5, 0.5).color(0xFFAA33);
    private static final PointLight OTHER = PointLight.at(3.5, 64.5, 0.5).color(0x33AAFF);

    /** What was handed over as Luminel started, the groups set before it, and the kit. */
    private static List<String> handedOver;
    private static KeyedLightGroup<Object> early;
    private static TestLuminel luminel;

    @BeforeAll
    static void lightsSetByKeyBeforeLuminelStarts() {
        LightOwner before = LuminelApi.owner("early-mod");
        early = before.newKeyedGroup().shareKeys(true);
        early.set(Map.of("lamp", LAMP, "other", OTHER));
        early.set(Map.of("lamp", LAMP));
        KeyedLightGroup<Object> cleared = before.newKeyedGroup();
        cleared.set(Map.of("lamp", LAMP));
        cleared.clear();
        HandleLightGroup many = before.newHandleGroup();
        for (int light = 0; light < PendingLights.MOST_KEPT - 2; light++) {
            many.add(PointLight.at(light, 0, 0));
        }
        before.newKeyedGroup().set(Map.of("a", LAMP, "b", OTHER, "c", PointLight.at(9, 0, 0)));
        handedOver = TestLuminel.start().calls();
    }

    @BeforeEach
    void start() {
        luminel = TestLuminel.start().status(TestLuminel.Status.ownRenderer());
    }

    @Test
    void lightsSetByKeyBeforeLuminelStartsAreHandedOverAsTheLastMapOfEachGroupWithinTheBound() {
        assertEquals("shareKeys true", handedOver.get(0), "settings first");
        assertEquals(List.of("set 1 lights by key", "set 1 lights by key"),
            handedOver.stream().filter(call -> call.startsWith("set")).toList(),
            "the early group's last map, and one light of three within the bound");
    }

    @Test
    void aNullMapKeyOrLightIsRefusedChangingNothing() {
        KeyedLightGroup<Object> group = LuminelApi.owner("mymod").newKeyedGroup();
        group.set(Map.of("lamp", LAMP));
        Map<Object, Light> nullKey = new HashMap<>();
        nullKey.put(null, LAMP);
        Map<Object, Light> nullLight = new HashMap<>();
        nullLight.put("lamp", null);
        assertThrows(NullPointerException.class, () -> group.set(null));
        assertThrows(NullPointerException.class, () -> group.set(nullKey));
        assertThrows(NullPointerException.class, () -> group.set(nullLight));
        assertThrows(NullPointerException.class, () -> group.visibility(null));
        assertThrows(NullPointerException.class, () -> group.continued(null));
        assertEquals(Map.of("lamp", LAMP), luminel.keyedLights(group));
        assertEquals(List.of("set 1 lights by key"), luminel.calls());
    }

    @Test
    void theMapIsCopiedAndAnEmptyOneClears() {
        KeyedLightGroup<Object> group = LuminelApi.owner("mymod").newKeyedGroup();
        Map<Object, Light> given = new HashMap<>(Map.of("lamp", LAMP));
        group.set(given);
        given.put("other", OTHER);
        assertEquals(Map.of("lamp", LAMP), luminel.keyedLights(group), "a change to the map after the call unseen");
        group.set(Map.of());
        assertEquals(Map.of(), luminel.keyedLights(group));
    }

    @Test
    void aGroupTypedByItsKeysTakesAndAnswersThoseKeys() {
        KeyedLightGroup<Integer> tubes = LuminelApi.owner("mymod").newKeyedGroup();
        tubes.set(Map.of(0, LAMP, 5, OTHER));
        luminel.frame();
        assertEquals(Map.of(0, LAMP, 5, OTHER), luminel.keyedLights(tubes));
        assertEquals(1F, tubes.visibility(5), "an int is a key, never an index");
        assertEquals(LightState.NONE, tubes.state(1));
        luminel.visibility(tubes, 5, 0.5F);
        assertEquals(0.5F, tubes.visibility(5));
    }

    @Test
    void aKeysLightIsShownAndContinuedByKey() {
        LightOwner owner = LuminelApi.owner("mymod");
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        from.set(Map.of("lamp", LAMP));
        luminel.frame();
        assertEquals(1F, from.visibility("lamp"));
        assertTrue(from.drawn("lamp"));
        luminel.visibility(from, "lamp", 0.25F);
        assertEquals(0.25F, from.visibility("lamp"));
        assertFalse(from.continued("lamp"), "lit anew");
        from.set(Map.of());
        to.set(Map.of("lamp", LAMP));
        assertTrue(to.continued("lamp"), "taken from those waiting");
        assertEquals(0.25F, to.visibility("lamp"), "the same light, at its fade");
        assertEquals(0F, from.visibility("lamp"));
        assertEquals(List.of("shareKeys true", "set 1 lights by key", "set 0 lights by key", "shareKeys true",
            "set 1 lights by key"), luminel.calls());
        assertTrue(luminel.settings(to).shareKeys());
        assertFalse(luminel.settings(owner.newKeyedGroup()).shareKeys(), "off by default");
    }
}
