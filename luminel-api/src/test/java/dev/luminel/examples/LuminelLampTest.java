package dev.luminel.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.luminel.api.Light;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.testkit.TestLuminel;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The guide's unit test of its lamp, against the test kit; in a JVM of its own here, beside the API's own tests. */
@Tag("startsApi")
class LuminelLampTest {
    private final LightOwner mymod = LuminelApi.owner("mymod");
    private TestLuminel luminel;

    @BeforeEach
    void startLuminel() {
        luminel = TestLuminel.start();
    }

    @Test
    void theLampLightsItsBlockUntilItStopsTicking() {
        LuminelLamp lamp = new LuminelLamp();
        lamp.tick(new BlockPos(4, 64, -2));
        assertEquals(List.of(PointLight.at(4.5, 64.5, -1.5).colour(0xFFAA33).reach(Light.reachOfLevel(14))
            .standingIn(true)), luminel.lights(mymod));
        assertEquals(1F, lamp.shown());
        luminel.tick(20);
        assertEquals(List.of(), luminel.lights(mymod), "gone a second after the last tick");
    }

    @Test
    void theLampKnowsWhenNothingIsDrawn() {
        luminel.status(LightStatus.none());
        LuminelLamp lamp = new LuminelLamp();
        lamp.tick(new BlockPos(4, 64, -2));
        assertEquals(0F, lamp.shown());
    }
}
