package dev.luminel.api;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Luminel's side of the API, which owners, groups and handles hand their calls to: what keeps them until
 * {@link LuminelApi#start}, then Luminel's registry. Public only so the registry can implement it: mods never touch
 * it, and it may change in any version. Calls come with their arguments checked and on the client's main thread,
 * except {@link #status()}, {@link #level()} and those for the drawings after the lights, which come on any thread.
 */
public interface LightEngine {
    /** Places a light in the group, known from now on by its new handle. */
    void add(LightGroup group, LightHandle handle, Light light);

    /** Replaces the light of the handle; nothing happens if it is removed. */
    void set(LightHandle handle, Light light);

    /** Makes the group's lights exactly these, matched by index in placing order, and starts its lease over. */
    void set(LightGroup group, List<? extends Light> lights);

    /**
     * Makes the group's lights exactly these, each kept by its key, a new key continuing a light waiting under it, and
     * starts its lease over; the map is an immutable copy.
     */
    void set(LightGroup group, Map<?, ? extends Light> lights);

    /** Lights a light with no handle, whole, for that many ticks from the first frame drawing it, then fades it out. */
    void flash(LightGroup group, Light light, int ticks);

    /** The light the handle draws now, or null once it is removed. */
    Light light(LightHandle handle);

    /** Takes the light of the handle away; nothing happens if it is removed already. */
    void remove(LightHandle handle);

    /**
     * The fade the handle's light is drawn at in the frame being drawn, known while the mods' renderers run, before the
     * frame's lights are chosen; 0 where it is not drawn or is removed.
     */
    float shown(LightHandle handle);

    /** The fade the group's light at that index, in the order placed, is drawn at in the frame being drawn, or 0. */
    float shown(LightGroup group, int index);

    /**
     * The fade the group's light for that key is drawn at in the frame being drawn, or, where it holds none, that of
     * the light waiting under the key that its next set would continue; 0 where neither is drawn.
     */
    float shownFor(LightGroup group, Object key);

    /** Whether the group's last set by key took its light for that key from those waiting under it. */
    boolean continued(LightGroup group, Object key);

    /**
     * How the group's light for that key fared in the last frame drawn, or where it holds none, whether one waits under
     * the key that its next set would continue; never {@link LightState#OTHER_LEVEL}, which the group answers itself.
     */
    LightState whyFor(LightGroup group, Object key);

    /** Whether the light of the handle is gone: removed, cleared, its lease run out or its level left. */
    boolean removed(LightHandle handle);

    /** Takes every light of the group away. */
    void clear(LightGroup group);

    /** Takes every light of the owner's groups away. */
    void clear(LightOwner owner);

    /** Whether the group has lights placed, by add or by set, its flashes aside. */
    boolean hasLights(LightGroup group);

    /** Starts the group's lease over; nothing happens if it has none. */
    void renew(LightGroup group);

    /** Gives the group the settings given, leaving those it does not give as they are. */
    void settings(LightGroup group, GroupSettings given);

    /** What Luminel can do at the moment; asked from any thread. */
    LightStatus status();

    /**
     * The level the client is in now, by its object, or null outside one, which a group made for a level
     * ({@link LightOwner#group(Object)}) is compared with; asked from any thread.
     */
    Object level();

    /** Has that called each frame once Luminel's own renderer has laid its light; handed over on any thread. */
    void afterLights(Consumer<LitFrame> drawing);

    /** Whether that, handed to {@link #afterLights}, is still called: neither dropped for throwing nor stopped. */
    boolean callsAfterLights(Consumer<LitFrame> drawing);

    /** Stops calling that after the lights; nothing happens if it is not called. */
    void stopAfterLights(Consumer<LitFrame> drawing);

    /**
     * A group's settings as given, each null (a lease 0) where not given, the engine holding a group to
     * {@link #defaults()} until given others; a value the group, the calls kept before Luminel starts and the engine
     * share.
     */
    final class GroupSettings {
        /** No settings given; the only settings that give none. */
        static final GroupSettings NONE = new GroupSettings(null, false, null, 0, null, null, null);
        private static final GroupSettings DEFAULTS = new GroupSettings(LightPriority.NORMAL, true, null, 0, true,
            true, false);

        private final LightPriority priority;
        private final boolean givesPose;
        private final PoseSource pose;
        private final int leaseTicks;
        private final Boolean shadows;
        private final Boolean smooth;
        private final Boolean shareKeys;

        private GroupSettings(LightPriority priority, boolean givesPose, PoseSource pose, int leaseTicks,
            Boolean shadows, Boolean smooth, Boolean shareKeys) {
            this.priority = priority;
            this.givesPose = givesPose;
            this.pose = pose;
            this.leaseTicks = leaseTicks;
            this.shadows = shadows;
            this.smooth = smooth;
            this.shareKeys = shareKeys;
        }

        /**
         * The settings every group starts with, the one place they are held: normal priority, world coordinates, no
         * lease, shadows on, smooth and sharing no keys.
         */
        public static GroupSettings defaults() {
            return DEFAULTS;
        }

        /** How the group's lights rank when there are more than can be drawn. */
        public LightPriority priority() {
            return priority;
        }

        /** Whether a pose was given; {@link #pose()} is then the pose, or null for world coordinates. */
        public boolean givesPose() {
            return givesPose;
        }

        /** The pose given, null for world coordinates; meaningful only where {@link #givesPose()} says one is. */
        public PoseSource pose() {
            return pose;
        }

        /** The ticks the group keeps its lights unless renewed. */
        public int leaseTicks() {
            return leaseTicks;
        }

        /** Whether solid blocks stop the group's lights. */
        public Boolean shadows() {
            return shadows;
        }

        /** Whether the group's lights' colour and intensity are eased between client ticks. */
        public Boolean smooth() {
            return smooth;
        }

        /** Whether lights taken away by key pass between the group and the owner's other groups sharing keys. */
        public Boolean shareKeys() {
            return shareKeys;
        }

        GroupSettings priority(LightPriority given) {
            return new GroupSettings(given, givesPose, pose, leaseTicks, shadows, smooth, shareKeys);
        }

        GroupSettings follow(PoseSource given) {
            return new GroupSettings(priority, true, given, leaseTicks, shadows, smooth, shareKeys);
        }

        GroupSettings lease(int ticks) {
            return new GroupSettings(priority, givesPose, pose, ticks, shadows, smooth, shareKeys);
        }

        GroupSettings shadows(boolean on) {
            return new GroupSettings(priority, givesPose, pose, leaseTicks, on, smooth, shareKeys);
        }

        GroupSettings smooth(boolean on) {
            return new GroupSettings(priority, givesPose, pose, leaseTicks, shadows, on, shareKeys);
        }

        GroupSettings shareKeys(boolean on) {
            return new GroupSettings(priority, givesPose, pose, leaseTicks, shadows, smooth, on);
        }

        /** These settings, with those of {@code earlier} that these do not give. */
        GroupSettings over(GroupSettings earlier) {
            if (earlier == NONE) {
                return this;
            }
            return new GroupSettings(priority != null ? priority : earlier.priority, givesPose || earlier.givesPose,
                givesPose ? pose : earlier.pose, leaseTicks > 0 ? leaseTicks : earlier.leaseTicks,
                shadows != null ? shadows : earlier.shadows, smooth != null ? smooth : earlier.smooth,
                shareKeys != null ? shareKeys : earlier.shareKeys);
        }

        @Override
        public String toString() {
            return Stream.of(priority == null ? null : "priority " + priority, givesPose ? "follow " + pose : null,
                    leaseTicks > 0 ? "lease " + leaseTicks : null, shadows == null ? null : "shadows " + shadows,
                    smooth == null ? null : "smooth " + smooth, shareKeys == null ? null : "shareKeys " + shareKeys)
                .filter(Objects::nonNull).collect(Collectors.joining(", "));
        }
    }
}
