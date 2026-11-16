package dev.luminel.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * An engine for the API's tests, and the examples', to start it with: it notes each call it is handed, in order, gives
 * back no light and says it draws points. The API starts once in a JVM, so a test class starts one of these at most
 * once.
 */
public final class RecordingEngine implements LightEngine {
    /** What the engine was handed, call by call. */
    public final List<String> handed = new ArrayList<>();
    /** The lights a group was last set to, for a test that looks at them. */
    public List<Light> lastSet = List.of();
    /** What mods handed over to draw after the lights, for a test to call. */
    public final List<Consumer<LitFrame>> drawings = new ArrayList<>();
    /** Whether the engine says it announces the moment after the lights. */
    public boolean announces;

    @Override
    public void add(LightGroup group, LightHandle handle, Light light) {
        handed.add("add " + light);
    }

    @Override
    public void set(LightHandle handle, Light light) {
        handed.add("set " + light);
    }

    @Override
    public void set(LightGroup group, List<? extends Light> lights) {
        handed.add("set " + lights.size() + " lights");
        lastSet = List.copyOf(lights);
    }

    @Override
    public void flash(LightGroup group, Light light, int ticks) {
        handed.add("flash " + ticks + " " + light);
    }

    @Override
    public Light light(LightHandle handle) {
        return null;
    }

    @Override
    public float shown(LightHandle handle) {
        return 0F;
    }

    @Override
    public float shown(LightGroup group, int position) {
        return 0F;
    }

    @Override
    public void remove(LightHandle handle) {
        handed.add("remove");
    }

    @Override
    public boolean removed(LightHandle handle) {
        return false;
    }

    @Override
    public void clear(LightGroup group) {
        handed.add("clear group");
    }

    @Override
    public void clear(LightOwner owner) {
        handed.add("clear owner");
    }

    @Override
    public void priority(LightGroup group, LightPriority priority) {
        handed.add("priority " + priority);
    }

    @Override
    public void follow(LightGroup group, PoseSource pose) {
        handed.add("follow " + pose);
    }

    @Override
    public void lease(LightGroup group, int ticks) {
        handed.add("lease " + ticks);
    }

    @Override
    public void renew(LightGroup group) {
        handed.add("renew");
    }

    @Override
    public void shadows(LightGroup group, boolean on) {
        handed.add("shadows " + on);
    }

    @Override
    public void smooth(LightGroup group, boolean on) {
        handed.add("smooth " + on);
    }

    @Override
    public LightStatus status() {
        return LightStatus.none().backend("recording").drawing(true).maxLights(1).kinds(Set.of(PointLight.class))
            .afterLights(announces);
    }

    @Override
    public void afterLights(Consumer<LitFrame> drawing) {
        handed.add("after lights");
        drawings.add(drawing);
    }
}
