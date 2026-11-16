package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.testkit.TestLuminel;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A group given lights both one by one and all at once, which a set makes take the places of the lights added: the
 * log says so once for the mod, naming it, whichever way came first; a group kept to one way, a flash, or a group
 * cleared, by clear or an empty set, and then given lights the other way, says nothing.
 */
@Tag("startsApi")
class MixedGroupTest {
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

    @BeforeAll
    static void startLuminel() {
        TestLuminel.start();
    }

    @BeforeEach
    void noteTheLog() {
        LOG.addHandler(noting);
    }

    @AfterEach
    void stopNoting() {
        LOG.removeHandler(noting);
    }

    @Test
    void aGroupGivenLightsByAddAndBySetIsLoggedOnceForTheMod() {
        LightOwner owner = LuminelApi.owner("mixing-mod");
        LightGroup strip = owner.group();
        strip.add(PointLight.at(0, 0, 0));
        strip.set(List.of(PointLight.at(1, 0, 0)));
        strip.add(PointLight.at(2, 0, 0));
        LightGroup other = owner.group();
        other.set(List.of(PointLight.at(3, 0, 0)));
        other.add(PointLight.at(4, 0, 0));
        assertEquals(1, logged.size(), "once for the mod: " + logged);
        assertTrue(logged.get(0).startsWith("mixing-mod gives a group of its lights both"), logged.get(0));
    }

    @Test
    void aSetBeforeAnAddIsLoggedToo() {
        LightGroup strip = LuminelApi.owner("set-first-mod").group();
        strip.set(List.of(PointLight.at(0, 0, 0)));
        strip.add(PointLight.at(1, 0, 0));
        assertEquals(1, logged.size(), String.valueOf(logged));
    }

    @Test
    void aGroupKeptToOneWayAFlashOrAGroupClearedSayNothing() {
        LightOwner owner = LuminelApi.owner("tidy-mod");
        LightGroup lamps = owner.group();
        lamps.add(PointLight.at(0, 0, 0));
        lamps.flash(PointLight.at(0, 0, 0), 2);
        lamps.set(List.of());
        lamps.set(List.of(PointLight.at(0, 0, 0)));
        LightGroup strip = owner.group();
        strip.set(List.of(PointLight.at(1, 0, 0)));
        strip.flash(PointLight.at(1, 0, 0), 2);
        strip.clear();
        strip.add(PointLight.at(2, 0, 0));
        assertEquals(List.of(), logged);
    }
}
