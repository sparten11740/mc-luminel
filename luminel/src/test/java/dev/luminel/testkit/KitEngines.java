package dev.luminel.testkit;

import dev.luminel.api.engine.LightEngine;

/**
 * The test kit as Luminel's own contract test reaches it: a kit apart from the API and the engine behind it, so that
 * the test can hand the same calls to the kit and to the registry it stands in for.
 */
public final class KitEngines {
    private KitEngines() {
    }

    /** A fresh kit, not started with the API. */
    public static TestLuminel apart() {
        return TestLuminel.apart();
    }

    /** The kit's side of the API, which takes the calls owners, groups and handles make. */
    public static LightEngine engineOf(TestLuminel kit) {
        return kit.engine();
    }
}
