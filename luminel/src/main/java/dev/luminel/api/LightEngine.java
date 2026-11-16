package dev.luminel.api;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Luminel's side of the API: what owners, groups and handles hand their calls to. Luminel's light registry implements
 * it and starts it once, as Luminel starts on a client ({@link LuminelApi#start}); until then the calls are kept and
 * handed over then. Mods never implement or call it: it is public only so that Luminel's internals, outside this
 * package, can implement it, and it may change in any version. Every call comes with its arguments checked, and every
 * call but {@link #status()} and {@link #afterLights} on the client's main thread, already checked; those two come on
 * any thread.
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

    /**
     * Whether the group has lights placed, by add or by set, its flashes aside: none once they are all removed, it is
     * cleared, its owner is, its lease runs out or its level is left.
     */
    boolean hasLights(LightGroup group);

    /** Starts the group's lease over; nothing happens if it has none. */
    void renew(LightGroup group);

    /** Gives the group the settings given, leaving those it does not give as they are. */
    void settings(LightGroup group, GroupSettings given);

    /** What Luminel can do at the moment; asked from any thread, so it is kept where every thread sees it. */
    LightStatus status();

    /**
     * Has that called each frame once Luminel's own renderer has laid the frame's light on the picture; handed over on
     * any thread.
     */
    void afterLights(Consumer<LitFrame> drawing);

    /**
     * A group's settings as given to it, null (a lease of 0 ticks) where one was not given, the engine holding a group
     * to {@link #defaults()} until given others; a value, so that the group, the calls kept before Luminel starts and
     * the engine share it unchanged.
     */
    final class GroupSettings {
        /** No settings given; the only settings that give none. */
        static final GroupSettings NONE = new GroupSettings(null, false, null, 0, null, null);
        private static final GroupSettings DEFAULTS = new GroupSettings(LightPriority.NORMAL, true, null, 0, true,
            true);

        private final LightPriority priority;
        private final boolean givesPose;
        private final PoseSource pose;
        private final int leaseTicks;
        private final Boolean shadows;
        private final Boolean smooth;

        private GroupSettings(LightPriority priority, boolean givesPose, PoseSource pose, int leaseTicks,
            Boolean shadows, Boolean smooth) {
            this.priority = priority;
            this.givesPose = givesPose;
            this.pose = pose;
            this.leaseTicks = leaseTicks;
            this.shadows = shadows;
            this.smooth = smooth;
        }

        /**
         * The settings every group starts with, as {@link LightGroup} promises them: normal priority, world
         * coordinates, no lease, shadows on and smooth; the one place they are held.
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

        GroupSettings priority(LightPriority given) {
            return new GroupSettings(given, givesPose, pose, leaseTicks, shadows, smooth);
        }

        GroupSettings follow(PoseSource given) {
            return new GroupSettings(priority, true, given, leaseTicks, shadows, smooth);
        }

        GroupSettings lease(int ticks) {
            return new GroupSettings(priority, givesPose, pose, ticks, shadows, smooth);
        }

        GroupSettings shadows(boolean on) {
            return new GroupSettings(priority, givesPose, pose, leaseTicks, on, smooth);
        }

        GroupSettings smooth(boolean on) {
            return new GroupSettings(priority, givesPose, pose, leaseTicks, shadows, on);
        }

        /** These settings, with those of {@code earlier} that these do not give. */
        GroupSettings over(GroupSettings earlier) {
            if (earlier == NONE) {
                return this;
            }
            return new GroupSettings(priority != null ? priority : earlier.priority, givesPose || earlier.givesPose,
                givesPose ? pose : earlier.pose, leaseTicks > 0 ? leaseTicks : earlier.leaseTicks,
                shadows != null ? shadows : earlier.shadows, smooth != null ? smooth : earlier.smooth);
        }

        @Override
        public String toString() {
            return Stream.of(priority == null ? null : "priority " + priority, givesPose ? "follow " + pose : null,
                    leaseTicks > 0 ? "lease " + leaseTicks : null, shadows == null ? null : "shadows " + shadows,
                    smooth == null ? null : "smooth " + smooth)
                .filter(Objects::nonNull).collect(Collectors.joining(", "));
        }
    }
}
