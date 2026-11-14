package dev.luminel.client;

import dev.luminel.Luminel;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import java.util.ArrayList;
import java.util.List;

/**
 * The lights the command has placed for testing, in a group of Luminel's own, placed through the public API as any
 * other mod's are, so that the command tries the API as consumers find it.
 */
public final class TestLights {
    private final LightGroup group = LuminelApi.owner(Luminel.MOD_ID).group();
    private final List<LightHandle> placed = new ArrayList<>();

    /** Places a light, as a consumer would. */
    public void add(Light light) {
        placed.add(group.add(light));
    }

    /** Takes away every light the command has placed and says how many were still there. */
    public int clear() {
        int count = count();
        group.clear();
        placed.clear();
        return count;
    }

    /** How many of the command's lights are still placed: leaving a level takes them away. */
    public int count() {
        return (int) placed.stream().filter(handle -> !handle.removed()).count();
    }
}
