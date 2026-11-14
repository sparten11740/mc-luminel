package dev.lightspike.client;

import dev.lightspike.api.LightHandle;
import dev.lightspike.api.Lights;
import dev.lightspike.api.PointLight;
import java.util.ArrayList;
import java.util.List;

/** The lights the command has placed for testing, kept so that it can clear them again. */
public final class TestLights {
    private final List<LightHandle> placed = new ArrayList<>();

    /** Places a light through the API, as a consumer would. */
    public void add(PointLight light) {
        placed.add(Lights.add(light));
    }

    /** Removes every light placed by the command and says how many there were. */
    public int clear() {
        int count = placed.size();
        placed.forEach(LightHandle::remove);
        placed.clear();
        return count;
    }

    public int count() {
        return placed.size();
    }
}
