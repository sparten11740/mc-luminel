package dev.luminel.api.engine;

import dev.luminel.api.LightPriority;
import dev.luminel.api.PoseSource;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Immutable group settings shared by the API, pending calls and engine. Start with {@link #none()} for a partial
 * update. Each setter returns a copy. Apply it {@link #over over} earlier values to keep unspecified fields.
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

    /** Returns the shared empty update. Every setting is unspecified. */
    public static GroupSettings none() {
        return NONE;
    }

    /** Returns normal priority, world coordinates, no lease, shadows and smoothing on, and key sharing off. */
    public static GroupSettings defaults() {
        return DEFAULTS;
    }

    /** Returns the priority or null if unspecified. */
    public LightPriority priority() {
        return priority;
    }

    /** Whether the update explicitly sets or clears the pose. */
    public boolean givesPose() {
        return givesPose;
    }

    /** Returns the pose or null. A null pose selects world coordinates only when {@link #givesPose()} is true. */
    public PoseSource pose() {
        return pose;
    }

    /** Returns the lease length in ticks, 0 to remove it or null to leave it alone. */
    public Integer leaseTicks() {
        return leaseTicks;
    }

    /** Returns the shadow request or null if unspecified. */
    public Boolean shadows() {
        return shadows;
    }

    /** Returns the smoothing request or null if unspecified. */
    public Boolean smooth() {
        return smooth;
    }

    /** Returns the key sharing request or null if unspecified. */
    public Boolean shareKeys() {
        return shareKeys;
    }

    /** Sets the priority. Null leaves priority unspecified in the returned update. */
    public GroupSettings priority(LightPriority given) {
        return new GroupSettings(given, givesPose, pose, leaseTicks, shadows, smooth, shareKeys);
    }

    /** Sets the pose. Null explicitly restores world coordinates. */
    public GroupSettings follow(PoseSource given) {
        return new GroupSettings(priority, true, given, leaseTicks, shadows, smooth, shareKeys);
    }

    /** Sets a lease in ticks. Zero or less clears the lease. */
    public GroupSettings lease(int ticks) {
        return new GroupSettings(priority, givesPose, pose, Math.max(ticks, 0), shadows, smooth, shareKeys);
    }

    /** Sets whether the group requests shadows. */
    public GroupSettings shadows(boolean on) {
        return new GroupSettings(priority, givesPose, pose, leaseTicks, on, smooth, shareKeys);
    }

    /** Sets whether the group interpolates changes to smooth lights. */
    public GroupSettings smooth(boolean on) {
        return new GroupSettings(priority, givesPose, pose, leaseTicks, shadows, on, shareKeys);
    }

    /** Sets whether the group can exchange keyed lights with other groups of this owner. */
    public GroupSettings shareKeys(boolean on) {
        return new GroupSettings(priority, givesPose, pose, leaseTicks, shadows, smooth, on);
    }

    /** Fills fields omitted from this update with their values from the earlier settings. */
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
