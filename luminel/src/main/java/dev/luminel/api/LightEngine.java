package dev.luminel.api;

import java.util.List;
import java.util.function.Consumer;

/**
 * Luminel's side of the API: what owners, groups and handles hand their calls to. Luminel's light registry implements
 * it and starts it once, as Luminel starts on a client ({@link LuminelApi#start}); until then the calls are kept and
 * handed over then. Mods never implement or call it: it is public only so that Luminel's internals, outside this
 * package, can implement it, and it may change in any version. Every call but {@link #status()} comes on the client's
 * main thread, already checked, with its arguments checked too.
 */
public interface LightEngine {
    /** Places a light in the group, known from now on by its new handle. */
    void add(LightGroup group, LightHandle handle, Light light);

    /** Replaces the light of the handle; nothing happens if it is removed. */
    void set(LightHandle handle, Light light);

    /**
     * Makes the group's lights exactly these: each takes the place of the group's light at the same position, in the
     * order they were placed, the positions it lacks are added and those past the last are removed; the group's lease
     * starts over.
     */
    void set(LightGroup group, List<? extends Light> lights);

    /**
     * Lights a light in the group with no handle, at full strength from the first frame after, for that many ticks
     * from the first frame that draws it, then lets it fade out.
     */
    void flash(LightGroup group, Light light, int ticks);

    /** The light the handle draws now, or null once it is removed. */
    Light light(LightHandle handle);

    /** Takes the light of the handle away; nothing happens if it is removed already. */
    void remove(LightHandle handle);

    /**
     * The fade the light of the handle is drawn at in the frame being drawn, from 0 to 1, known while the mods'
     * renderers run, before the frame's lights are chosen: 0 where it is not drawn, the backend not showing it, or it
     * is removed.
     */
    float shown(LightHandle handle);

    /** The fade the group's light at that position, in the order placed, is drawn at in the frame being drawn, or 0. */
    float shown(LightGroup group, int position);

    /** Whether the light of the handle is gone: removed, cleared, its lease run out or its level left. */
    boolean removed(LightHandle handle);

    /** Takes every light of the group away. */
    void clear(LightGroup group);

    /** Takes every light of the owner's groups away. */
    void clear(LightOwner owner);

    /** Sets how the group's lights rank when there are more than can be drawn. */
    void priority(LightGroup group, LightPriority priority);

    /** Has the group's lights move with the pose given each frame, or stay where they are put when it is null. */
    void follow(LightGroup group, PoseSource pose);

    /** Clears the group's lights unless it is renewed within that many client ticks, again and again. */
    void lease(LightGroup group, int ticks);

    /** Starts the group's lease over; nothing happens if it has none. */
    void renew(LightGroup group);

    /** Sets whether solid blocks stop the group's lights. */
    void shadows(LightGroup group, boolean on);

    /** Sets whether the group's lights' colour and intensity are eased between client ticks. */
    void smooth(LightGroup group, boolean on);

    /** What Luminel can do at the moment; asked from any thread, so it is kept where every thread sees it. */
    LightStatus status();

    /** Has that called each frame once Luminel's own renderer has laid the frame's light on the picture. */
    void afterLights(Consumer<LitFrame> drawing);
}
