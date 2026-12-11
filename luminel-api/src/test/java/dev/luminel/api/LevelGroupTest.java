package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.testkit.TestLuminel;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A group made for a level places lights while the client is in it alone: cleared as the client leaves, it places
 * none after, whatever it is given, even back in the same object; made while the client is in no level, it lights
 * once the client enters its own; one made for another level places none and is logged once for the mod, no sooner
 * than the client is in a level; groups for no level are left as they were.
 */
@Tag("startsApi")
class LevelGroupTest {
    /** The API's log as Java's own logging holds it, where no other logging takes the API's. */
    private static final Logger LOG = Logger.getLogger("luminel");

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

    private TestLuminel luminel;

    @BeforeEach
    void startLuminelAndNoteTheLog() {
        luminel = TestLuminel.start().status(TestLuminel.Status.ownRenderer());
        LOG.addHandler(noting);
    }

    @AfterEach
    void stopNoting() {
        LOG.removeHandler(noting);
    }

    @Test
    void aGroupMadeForTheClientsLevelPlacesLightsInIt() {
        Object level = new Object();
        luminel.enterLevel(level);
        LightGroup lamp = LuminelApi.owner("level-mod").newGroup(level);
        HandleLightGroup strip = LuminelApi.owner("level-mod").newHandleGroup(level);
        lamp.set(List.of(PointLight.at(0, 0, 0)));
        LightHandle added = strip.add(PointLight.at(1, 0, 0));
        assertEquals(1, luminel.lights(lamp).size());
        assertEquals(1, luminel.lights(strip).size());
        assertFalse(added.removed());
        assertEquals(List.of(), logged, "nothing to say");
    }

    @Test
    void leavingItsLevelClearsTheGroupWhichPlacesNothingAfter() {
        Object level = new Object();
        luminel.enterLevel(level);
        LightGroup lamp = LuminelApi.owner("level-mod").newGroup(level);
        LightGroup anywhere = LuminelApi.owner("level-mod").newGroup();
        HandleLightGroup strip = LuminelApi.owner("level-mod").newHandleGroup(level);
        lamp.set(List.of(PointLight.at(0, 0, 0)));
        strip.add(PointLight.at(1, 0, 0));
        luminel.leaveLevel();
        assertEquals(List.of(), luminel.lights(lamp), "cleared as the client left");
        assertEquals(List.of(), luminel.lights(strip));
        lamp.set(List.of(PointLight.at(0, 0, 0)));
        LightHandle added = strip.add(PointLight.at(1, 0, 0));
        lamp.flash(PointLight.at(2, 0, 0), 5);
        assertEquals(List.of(), luminel.lights(lamp), "set places nothing");
        assertEquals(List.of(), luminel.lights(strip), "nor does add");
        assertEquals(List.of(), luminel.flashes(lamp), "nor does a flash");
        assertTrue(added.removed(), "the handle comes back removed");
        luminel.enterLevel(new Object());
        lamp.set(List.of(PointLight.at(0, 0, 0)));
        assertEquals(List.of(), luminel.lights(lamp), "nor in the next level");
        anywhere.set(List.of(PointLight.at(3, 0, 0)));
        assertEquals(1, luminel.lights(anywhere).size(), "a group for no level takes lights again as new");
    }

    @Test
    void aGroupLeftStaysLeftThoughTheClientComeBackToTheSameObject() {
        Object level = new Object();
        luminel.enterLevel(level);
        LightGroup lamp = LuminelApi.owner("level-mod").newGroup(level);
        lamp.set(List.of(PointLight.at(0, 0, 0)));
        luminel.enterLevel(new Object());
        lamp.set(List.of(PointLight.at(0, 0, 0)));
        luminel.enterLevel(level);
        lamp.set(List.of(PointLight.at(0, 0, 0)));
        assertEquals(List.of(), luminel.lights(lamp));
    }

    @Test
    void aGroupForAnotherLevelPlacesNothingAndIsLoggedOnceForTheMod() {
        luminel.enterLevel(new Object());
        LightOwner owner = LuminelApi.owner("other-level-mod");
        LightGroup copy = owner.newGroup(new StringBuilder("a copy of the world"));
        copy.set(List.of(PointLight.at(0, 0, 0)));
        owner.newGroup(new Object()).set(List.of(PointLight.at(1, 0, 0)));
        assertEquals(List.of(), luminel.lights(copy));
        assertEquals(List.of(), luminel.lights(owner));
        assertEquals(1, logged.size(), "once for the mod: " + logged);
        assertTrue(logged.get(0).startsWith("other-level-mod made a group of lights for a level that is not the"
            + " client's, a java.lang.StringBuilder"), logged.get(0));
    }

    @Test
    void aGroupForALevelNeedsOne() {
        assertThrows(NullPointerException.class, () -> LuminelApi.owner("level-mod").newGroup(null));
    }

    @Test
    void aGroupMadeBetweenLevelsPlacesNothingUntilItsLevelIsTheClients() {
        Object level = new Object();
        LightGroup lamp = LuminelApi.owner("between-levels-mod").newGroup(level);
        lamp.set(List.of(PointLight.at(0, 0, 0)));
        assertEquals(List.of(), luminel.lights(lamp), "no level yet");
        luminel.enterLevel(level);
        lamp.set(List.of(PointLight.at(0, 0, 0)));
        assertEquals(1, luminel.lights(lamp).size(), "its level now the client's");
        assertEquals(List.of(), logged, "nothing to say while the client was in no level");
    }

    @Test
    void aGroupMadeBetweenLevelsForAnotherIsLoggedOnceTheClientIsInItsOwn() {
        LightGroup copy = LuminelApi.owner("between-copy-mod").newGroup(new StringBuilder("a server's level"));
        copy.set(List.of(PointLight.at(0, 0, 0)));
        assertEquals(List.of(), logged, "the client in no level, nothing yet to tell");
        luminel.enterLevel(new Object());
        copy.set(List.of(PointLight.at(0, 0, 0)));
        assertEquals(List.of(), luminel.lights(copy));
        assertEquals(1, logged.size(), String.valueOf(logged));
        assertTrue(logged.get(0).contains("a java.lang.StringBuilder"), logged.get(0));
    }
}
