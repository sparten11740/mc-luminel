package dev.luminel.lights;

import dev.luminel.api.AbstractLightGroup;
import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightState;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitFrame;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import dev.luminel.api.SegmentLight;
import dev.luminel.api.engine.EngineSide;
import dev.luminel.api.engine.GroupSettings;
import dev.luminel.api.engine.LightEngine;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.joml.Matrix4d;

/**
 * The engine the tests start the API with: the API starts once a JVM, so this hands every call to the registry of the
 * test running. It draws frames from the origin for a backend showing every light, and keeps the game's timer the
 * registry reads.
 */
final class TestEngine implements LightEngine {
    /** How far the tests' game draws the world, in blocks. */
    static final double VIEW_DISTANCE = 64;
    /** The kinds a backend drawing no cones takes: points and segments. */
    static final Set<Class<? extends Light>> STRETCHES = Set.of(PointLight.class, SegmentLight.class);
    /** A pose putting its group nowhere, its matrix not a number, as a mod's broken pose may. */
    static final PoseSource NOWHERE = TestEngine::nowhere;
    private static final TestEngine ENGINE = new TestEngine();
    private static boolean started;
    /** How far the frame being drawn falls between two ticks, as the game's timer would say. */
    private static float timerReading;
    private static Object level;

    private LightRegistry registry = new LightRegistry(Ships.NONE, TestEngine::timer, TestEngine::clientLevel);

    /** A fresh registry behind the API, with no ships, which is started with this engine if it is not yet. */
    static LightRegistry freshRegistry() {
        return freshRegistry(Ships.NONE);
    }

    /** A fresh registry behind the API, placing lights aboard the ships given. */
    static LightRegistry freshRegistry(Ships ships) {
        if (!started) {
            started = true;
            EngineSide.start(ENGINE);
        }
        ENGINE.registry = new LightRegistry(ships, TestEngine::timer, TestEngine::clientLevel);
        timerReading = 0F;
        level = null;
        return ENGINE.registry;
    }

    private static boolean nowhere(float partialTick, Matrix4d localToWorld) {
        localToWorld.translation(Double.NaN, 0, 0);
        return true;
    }

    /** The game's timer the registries read: how far the frame being drawn falls between two ticks. */
    static double timer() {
        return timerReading;
    }

    /** The level the client is in, which the registries read: none, unless a test enters one. */
    static Object clientLevel() {
        return level;
    }

    /** Has the client enter that level, null for none, as the game swaps its level. */
    static void enterLevel(Object entered) {
        level = entered;
    }

    /** Moves the game's timer to a frame that far between two ticks, as it moves before the frame is drawn. */
    static void timerAt(float partialTick) {
        timerReading = partialTick;
    }

    /** The frame's lights for a backend taking {@code maxLights}, seen from the origin at that partial tick. */
    static List<? extends DrawnLight> frame(LightRegistry registry, int maxLights, float partialTick) {
        return frame(registry, maxLights, partialTick, Sight.EVERYTHING);
    }

    /** The frame's lights, seen from the origin at that partial tick with that sight. */
    static List<? extends DrawnLight> frame(LightRegistry registry, int maxLights, float partialTick, Sight sight) {
        timerAt(partialTick);
        return shownAll(registry, registry.frame(new Viewpoint(0, 0, 0, partialTick, VIEW_DISTANCE, sight), maxLights,
            LightKind.all()));
    }

    /** The frame's lights for a backend drawing only the kinds given, seen from the origin, seeing everything. */
    static List<? extends DrawnLight> frame(LightRegistry registry, int maxLights, Set<Class<? extends Light>> kinds) {
        timerAt(0F);
        return shownAll(registry, registry.frame(new Viewpoint(0, 0, 0, 0F, VIEW_DISTANCE, Sight.EVERYTHING),
            maxLights, kinds));
    }

    /** The frame's lights, once the backend has drawn them, showing every one. */
    private static List<? extends DrawnLight> shownAll(LightRegistry registry, List<? extends DrawnLight> drawn) {
        registry.noteShown(light -> true);
        return drawn;
    }

    /** A client tick, then a frame at its start. */
    static List<? extends DrawnLight> tickAndFrame(LightRegistry registry, int maxLights) {
        registry.tick(true);
        return frame(registry, maxLights, 0F);
    }

    @Override
    public void add(HandleLightGroup group, LightHandle handle, Light light) {
        registry.add(group, handle, light);
    }

    @Override
    public void set(LightHandle handle, Light light) {
        registry.set(handle, light);
    }

    @Override
    public void set(LightGroup group, List<? extends Light> lights) {
        registry.set(group, lights);
    }

    @Override
    public void set(KeyedLightGroup<?> group, Map<?, ? extends Light> lights) {
        registry.set(group, lights);
    }

    @Override
    public void flash(AbstractLightGroup group, Light light, int ticks) {
        registry.flash(group, light, ticks);
    }

    @Override
    public Light light(LightHandle handle) {
        return registry.light(handle);
    }

    @Override
    public float visibility(LightHandle handle) {
        return registry.visibility(handle);
    }

    @Override
    public LightState state(LightHandle handle) {
        return registry.state(handle);
    }

    @Override
    public boolean inSight(LightHandle handle) {
        return registry.inSight(handle);
    }

    @Override
    public float visibility(LightGroup group, int index) {
        return registry.visibility(group, index);
    }

    @Override
    public LightState state(LightGroup group, int index) {
        return registry.state(group, index);
    }

    @Override
    public boolean inSight(LightGroup group, int index) {
        return registry.inSight(group, index);
    }

    @Override
    public float visibility(KeyedLightGroup<?> group, Object key) {
        return registry.visibility(group, key);
    }

    @Override
    public boolean continued(KeyedLightGroup<?> group, Object key) {
        return registry.continued(group, key);
    }

    @Override
    public LightState state(KeyedLightGroup<?> group, Object key) {
        return registry.state(group, key);
    }

    @Override
    public boolean inSight(KeyedLightGroup<?> group, Object key) {
        return registry.inSight(group, key);
    }

    @Override
    public void remove(LightHandle handle) {
        registry.remove(handle);
    }

    @Override
    public boolean removed(LightHandle handle) {
        return registry.removed(handle);
    }

    @Override
    public void clear(AbstractLightGroup group) {
        registry.clear(group);
    }

    @Override
    public void clear(LightOwner owner) {
        registry.clear(owner);
    }

    @Override
    public void renew(AbstractLightGroup group) {
        registry.renew(group);
    }

    @Override
    public void settings(AbstractLightGroup group, GroupSettings given) {
        registry.settings(group, given);
    }

    @Override
    public void afterLights(Consumer<LitFrame> drawing) {
        registry.afterLights(drawing);
    }

    @Override
    public boolean callsAfterLights(Consumer<LitFrame> drawing) {
        return registry.callsAfterLights(drawing);
    }

    @Override
    public void stopAfterLights(Consumer<LitFrame> drawing) {
        registry.stopAfterLights(drawing);
    }

    @Override
    public LightStatus status() {
        return registry.status();
    }

    @Override
    public void marksFullBright(LightOwner owner, boolean marks) {
        registry.marksFullBright(owner, marks);
    }

    @Override
    public Object level() {
        return registry.level();
    }
}
