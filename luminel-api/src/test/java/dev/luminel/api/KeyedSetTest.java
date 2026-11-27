package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.testkit.TestLuminel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A group's lights set by key, as the API hands them over: kept before Luminel starts, the last map of each group and
 * within the bound, lights given another way taken away; a null map, key or light refused, changing nothing; the map
 * copied; an empty one clearing; a group given lights by key and another way logged once for the mod; whether a key's
 * light is shown and continued answered by key, and nothing by index; and sharing keys handed over as a setting.
 */
@Tag("startsApi")
class KeyedSetTest {
    /** The API's log as Java's own logging holds it, where no other logging takes the API's. */
    private static final Logger LOG = Logger.getLogger("luminel");
    private static final PointLight LAMP = PointLight.at(0.5, 64.5, 0.5).colour(0xFFAA33);
    private static final PointLight OTHER = PointLight.at(3.5, 64.5, 0.5).colour(0x33AAFF);

    /** What was handed over as Luminel started, the groups set before it, and the kit. */
    private static List<String> handedOver;
    private static LightGroup early;
    private static TestLuminel luminel;

    /** The messages logged while a test runs. */
    private final List<String> logged = new ArrayList<>();
    private final Handler noting = new Handler() {
        @Override
        public void publish(LogRecord record) {
            logged.add(record.getMessage());
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @BeforeAll
    static void lightsSetByKeyBeforeLuminelStarts() {
        LightOwner before = LuminelApi.owner("early-mod");
        early = before.group().shareKeys(true);
        early.set(Map.of("lamp", LAMP, "other", OTHER));
        early.set(Map.of("lamp", LAMP));
        LightGroup addedFirst = before.group();
        addedFirst.add(OTHER);
        addedFirst.set(Map.of("other", OTHER));
        LightGroup cleared = before.group();
        cleared.set(Map.of("lamp", LAMP));
        cleared.clear();
        LightGroup many = before.group();
        for (int light = 0; light < PendingLights.MOST_KEPT - 3; light++) {
            many.add(PointLight.at(light, 0, 0));
        }
        before.group().set(Map.of("a", LAMP, "b", OTHER, "c", PointLight.at(9, 0, 0)));
        handedOver = TestLuminel.start().calls();
    }

    @BeforeEach
    void startAndNoteTheLog() {
        luminel = TestLuminel.start();
        LOG.addHandler(noting);
    }

    @AfterEach
    void stopNoting() {
        LOG.removeHandler(noting);
    }

    @Test
    void lightsSetByKeyBeforeLuminelStartsAreHandedOverAsTheLastMapOfEachGroupWithinTheBound() {
        assertEquals("shareKeys true", handedOver.get(0), "settings first");
        assertEquals(List.of("set 1 lights by key", "set 1 lights by key", "set 1 lights by key"),
            handedOver.stream().filter(call -> call.startsWith("set")).toList(),
            "the early group's last map, the one given after an add, and one light of three within the bound");
        assertFalse(handedOver.contains("add " + OTHER), "the light added taken away by the set by key after it");
    }

    @Test
    void aNullMapKeyOrLightIsRefusedChangingNothing() {
        LightGroup group = LuminelApi.owner("mymod").group();
        group.set(Map.of("lamp", LAMP));
        Map<Object, Light> nullKey = new HashMap<>();
        nullKey.put(null, LAMP);
        Map<Object, Light> nullLight = new HashMap<>();
        nullLight.put("lamp", null);
        assertThrows(NullPointerException.class, () -> group.set((Map<Object, Light>) null));
        assertThrows(NullPointerException.class, () -> group.set(nullKey));
        assertThrows(NullPointerException.class, () -> group.set(nullLight));
        assertThrows(NullPointerException.class, () -> group.shownFor(null));
        assertThrows(NullPointerException.class, () -> group.continued(null));
        assertEquals(Map.of("lamp", LAMP), luminel.keyedLights(group));
        assertEquals(List.of("set 1 lights by key"), luminel.calls());
    }

    @Test
    void theMapIsCopiedAndAnEmptyOneClears() {
        LightGroup group = LuminelApi.owner("mymod").group();
        Map<Object, Light> given = new HashMap<>(Map.of("lamp", LAMP));
        group.set(given);
        given.put("other", OTHER);
        assertEquals(Map.of("lamp", LAMP), luminel.keyedLights(group), "a change to the map after the call unseen");
        group.set(Map.of());
        assertEquals(Map.of(), luminel.keyedLights(group));
        assertEquals(List.of(), luminel.lights(group));
    }

    @Test
    void aKeysLightIsShownAndContinuedByKeyAndNothingByIndex() {
        LightOwner owner = LuminelApi.owner("mymod");
        LightGroup from = owner.group().shareKeys(true);
        LightGroup to = owner.group().shareKeys(true);
        from.set(Map.of("lamp", LAMP));
        assertEquals(1F, from.shownFor("lamp"));
        assertTrue(from.drawnFor("lamp"));
        assertEquals(0F, from.shown(0), "nothing by index");
        assertFalse(from.drawn(0));
        luminel.shownFor(from, "lamp", 0.25F);
        assertEquals(0.25F, from.shownFor("lamp"));
        assertFalse(from.continued("lamp"), "lit anew");
        from.set(Map.of());
        to.set(Map.of("lamp", LAMP));
        assertTrue(to.continued("lamp"), "taken from those waiting");
        assertEquals(0.25F, to.shownFor("lamp"), "the same light, at its fade");
        assertEquals(0F, from.shownFor("lamp"));
        assertEquals(List.of("shareKeys true", "set 1 lights by key", "set 0 lights by key", "shareKeys true",
            "set 1 lights by key"), luminel.calls());
        assertTrue(luminel.settings(to).shareKeys());
        assertFalse(luminel.settings(owner.group()).shareKeys(), "off by default");
    }

    @Test
    void aGroupGivenLightsByKeyAndAnotherWayIsLoggedOnceForTheModWhichEverCameFirst() {
        LightOwner owner = LuminelApi.owner("mixing-by-key-mod");
        LightGroup listed = owner.group();
        listed.set(List.of(LAMP));
        listed.set(Map.of("other", OTHER));
        assertEquals(List.of(OTHER), luminel.lights(listed), "the light given by index taken away");
        LightGroup keyed = owner.group();
        keyed.set(Map.of("lamp", LAMP));
        keyed.add(OTHER);
        assertEquals(List.of(OTHER), luminel.lights(keyed), "the light given by key taken away");
        assertEquals(Map.of(), luminel.keyedLights(keyed));
        assertEquals(1, logged.size(), "once for the mod: " + logged);
        assertTrue(logged.get(0).startsWith("mixing-by-key-mod gives a group of its lights both by key"),
            logged.get(0));
    }

    @Test
    void aGroupEmptiedAndGivenLightsAnotherWaySaysNothing() {
        LightOwner owner = LuminelApi.owner("tidy-by-key-mod");
        LightGroup group = owner.group().lease(2);
        group.set(Map.of("lamp", LAMP));
        group.clear();
        group.set(List.of(LAMP));
        group.set(List.of());
        group.set(Map.of("lamp", LAMP));
        luminel.tick(2);
        group.add(OTHER);
        group.flash(LAMP, 2);
        assertEquals(List.of(), logged);
    }
}
