package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.testkit.TestLuminel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A group's lights set by where they lie, as the API hands them over: each keyed by {@link LightKey#at}, lights lying
 * alike told apart by their order and logged once a group, a null list or light refused changing nothing, an empty
 * list clearing, and a light let go continued by place where another group gives it from other corners and the other
 * way round.
 */
@Tag("startsApi")
class PlaceKeyedSetTest {
    private static final SegmentLight STRIP = SegmentLight.between(4, 64.05, 0.5, 9, 64.05, 0.5)
        .colors(0xFF3030, 0x3030FF).facing(0, 1, 0);
    private static final PointLight LAMP = PointLight.at(0.5, 64.5, 0.5).color(0xFFAA33);

    /** The API's log as Java's own logging holds it, where no other logging takes the API's. */
    private static final Logger LOG = Logger.getLogger("luminel");

    private TestLuminel luminel;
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

    @BeforeEach
    void startAndNoteTheLog() {
        luminel = TestLuminel.start().status(TestLuminel.Status.ownRenderer());
        LOG.addHandler(noting);
    }

    @AfterEach
    void stopNoting() {
        LOG.removeHandler(noting);
    }

    @Test
    void eachLightIsKeptByWhereItLies() {
        KeyedLightGroup<Object> group = LuminelApi.owner("mymod").newKeyedGroup();
        group.set(LightKey.byPlace(List.of(STRIP, LAMP)));
        assertEquals(Map.of(LightKey.at(STRIP), STRIP, LightKey.at(LAMP), LAMP), luminel.keyedLights(group));
        luminel.frame();
        assertEquals(1F, group.visibility(LightKey.at(STRIP)));
        assertEquals(List.of("set 2 lights by key"), luminel.calls());
        group.set(LightKey.byPlace(List.of()));
        assertEquals(Map.of(), luminel.keyedLights(group), "an empty list clears");
    }

    @Test
    void lightsLyingAlikeAreToldApartByTheirOrder() {
        KeyedLightGroup<Object> group = LuminelApi.owner("mymod").newKeyedGroup();
        PointLight dimmer = LAMP.intensity(0.5F);
        group.set(LightKey.byPlace(List.of(LAMP, STRIP, dimmer)));
        Map<Object, Light> kept = luminel.keyedLights(group);
        assertEquals(3, kept.size(), "both kept: " + kept);
        assertEquals(LAMP, kept.get(LightKey.at(LAMP)), "the first by LightKey.at");
        assertTrue(kept.containsValue(dimmer));
        group.set(LightKey.byPlace(List.of(LAMP, dimmer)));
        KeyedLightGroup<Object> other = LuminelApi.owner("mymod").newKeyedGroup();
        other.set(LightKey.byPlace(List.of(STRIP)));
        other.set(LightKey.byPlace(List.of(STRIP, STRIP)));
        assertEquals(2, logged.size(), "once a group, for each group: " + logged);
        assertTrue(logged.get(0).startsWith("mymod set a group of its lights by place with two lying alike, at "
            + "LightKey[point 0.5 64.5 0.5, alike 1]"), logged.get(0));
    }

    @Test
    void aNullListOrLightIsRefusedChangingNothing() {
        KeyedLightGroup<Object> group = LuminelApi.owner("mymod").newKeyedGroup();
        group.set(LightKey.byPlace(List.of(LAMP)));
        assertThrows(NullPointerException.class, () -> group.set(LightKey.byPlace(null)));
        assertThrows(NullPointerException.class, () -> group.set(LightKey.byPlace(Arrays.asList(STRIP, null))));
        assertEquals(Map.of(LightKey.at(LAMP), LAMP), luminel.keyedLights(group));
        assertEquals(List.of("set 1 lights by key"), luminel.calls());
    }

    @Test
    void aLightLetGoIsContinuedByPlaceFromOtherCornersAndTheOtherWayRound() {
        LightOwner owner = LuminelApi.owner("mymod");
        KeyedLightGroup<Object> from = owner.newKeyedGroup().shareKeys(true);
        KeyedLightGroup<Object> to = owner.newKeyedGroup().shareKeys(true);
        from.set(LightKey.byPlace(List.of(STRIP)));
        luminel.visibility(from, LightKey.at(STRIP), 0.75F);
        from.set(LightKey.byPlace(List.of()));
        SegmentLight fromOtherCorner = SegmentLight.between((5 + 4.1) - 0.1, 64.05, 0.5, (3 + 1.1) - 0.1, 64.05, 0.5)
            .colors(0x3030FF, 0xFF3030).facing(0, 1, 0);
        to.set(LightKey.byPlace(new ArrayList<>(List.of(fromOtherCorner))));
        assertTrue(to.continued(LightKey.at(fromOtherCorner)));
        assertEquals(0.75F, to.visibility(LightKey.at(STRIP)), "the same light, at its fade");
    }
}
