package dev.luminel.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The README's Java example, which mods copy: held verbatim in this package, outside the API's own, so it compiles
 * against the API's public types alone, and run here, setting and clearing its light before Luminel has started.
 */
class ReadmeExamplesTest {
    @Test
    void everyJavaExampleInTheReadmeIsHeldHereVerbatim() throws IOException {
        List<String> examples = HeldExamples.in("luminel.readme");
        assertFalse(examples.isEmpty(), "the README has Java examples");
        assertEquals(List.of(), HeldExamples.notHeld(examples), "not held verbatim in dev.luminel.examples");
    }

    @Test
    void theLampSetsAndClearsItsLightBeforeLuminelStarts() {
        LampLight lamp = new LampLight();
        lamp.tick(1.5, 64.5, -3.5);
        lamp.removed();
        assertFalse(LampLight.drawing());
    }
}
