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
 * other mod's are, so that the command tries the API as consumers find it. The client keeps one, as a loader may
 * register the command again.
 */
public final class TestLights {
    private final LightGroup group = LuminelApi.owner(Luminel.MOD_ID).group();
    private final List<LightHandle> placed = new ArrayList<>();

    /** Places lights, as a consumer would, letting go of the handles of those since taken away. */
    public void add(List<? extends Light> lights) {
        placed.removeIf(LightHandle::removed);
        lights.forEach(light -> placed.add(group.add(light)));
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
        placed.removeIf(LightHandle::removed);
        return placed.size();
    }
}
