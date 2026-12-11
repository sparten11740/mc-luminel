package dev.luminel.api.engine;

import dev.luminel.api.LightPriority;
import dev.luminel.api.PoseSource;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A group's settings as given, each null where not given, the engine holding a group to {@link #defaults()} until
 * given others; a value the group, the calls kept before Luminel starts and the engine share. Groups make theirs from
 * {@link #none()}, each wither giving one setting.
 */
public final class GroupSettings {
    private static final GroupSettings NONE = new GroupSettings(null, false, null, null, null, null, null);
    private static final GroupSettings DEFAULTS = new GroupSettings(LightPriority.NORMAL, true, null, 0, true, true,
        false);

    private final LightPriority priority;
    private final boolean givesPose;
    private final PoseSource pose;
    private final Integer leaseTicks;
    private final Boolean shadows;
    private final Boolean smooth;
    private final Boolean shareKeys;

    private GroupSettings(LightPriority priority, boolean givesPose, PoseSource pose, Integer leaseTicks,
        Boolean shadows, Boolean smooth, Boolean shareKeys) {
        this.priority = priority;
        this.givesPose = givesPose;
        this.pose = pose;
        this.leaseTicks = leaseTicks;
        this.shadows = shadows;
        this.smooth = smooth;
        this.shareKeys = shareKeys;
    }

    /** No settings given; the only settings that give none. */
    public static GroupSettings none() {
        return NONE;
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

    /** The ticks the group keeps its lights unless renewed, 0 for no lease. */
    public Integer leaseTicks() {
        return leaseTicks;
    }

    /** Whether solid blocks stop the group's lights. */
    public Boolean shadows() {
        return shadows;
    }

    /** Whether the group eases its smooth lights' color and intensity between client ticks. */
    public Boolean smooth() {
        return smooth;
    }

    /** Whether lights taken away by key pass between the group and the owner's other groups sharing keys. */
    public Boolean shareKeys() {
        return shareKeys;
    }

    public GroupSettings priority(LightPriority given) {
        return new GroupSettings(given, givesPose, pose, leaseTicks, shadows, smooth, shareKeys);
    }

    public GroupSettings follow(PoseSource given) {
        return new GroupSettings(priority, true, given, leaseTicks, shadows, smooth, shareKeys);
    }

    /** A lease of that many ticks, 0 for none. */
    public GroupSettings lease(int ticks) {
        return new GroupSettings(priority, givesPose, pose, Math.max(ticks, 0), shadows, smooth, shareKeys);
    }

    public GroupSettings shadows(boolean on) {
        return new GroupSettings(priority, givesPose, pose, leaseTicks, on, smooth, shareKeys);
    }

    public GroupSettings smooth(boolean on) {
        return new GroupSettings(priority, givesPose, pose, leaseTicks, shadows, on, shareKeys);
    }

    public GroupSettings shareKeys(boolean on) {
        return new GroupSettings(priority, givesPose, pose, leaseTicks, shadows, smooth, on);
    }

    /** These settings, with those of {@code earlier} that these do not give. */
    public GroupSettings over(GroupSettings earlier) {
        if (earlier == NONE) {
            return this;
        }
        return new GroupSettings(priority != null ? priority : earlier.priority, givesPose || earlier.givesPose,
            givesPose ? pose : earlier.pose, leaseTicks != null ? leaseTicks : earlier.leaseTicks,
            shadows != null ? shadows : earlier.shadows, smooth != null ? smooth : earlier.smooth,
            shareKeys != null ? shareKeys : earlier.shareKeys);
    }

    @Override
    public String toString() {
        String lease = leaseTicks == null ? null : leaseTicks > 0 ? "lease " + leaseTicks : "no lease";
        return Stream.of(priority == null ? null : "priority " + priority, givesPose ? "follow " + pose : null, lease,
                shadows == null ? null : "shadows " + shadows, smooth == null ? null : "smooth " + smooth,
                shareKeys == null ? null : "shareKeys " + shareKeys)
            .filter(Objects::nonNull).collect(Collectors.joining(", "));
    }
}
