package dev.luminel.testkit;

import dev.luminel.api.Light;
import dev.luminel.api.LightEngine.GroupSettings;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.PoseSource;
import java.util.ArrayList;
import java.util.List;

/**
 * What the kit holds of a group, as Luminel holds it: its lights by position, its flashes, its settings with Luminel's
 * defaults for those never given, and the ticks left of its lease. Its set and lease follow Luminel's registry, which
 * the kit cannot reach, and a test in Luminel's build plays one script against both to hold them alike.
 */
final class KeptGroup {
    final LightOwner owner;
    /** The group's lights in the order placed, which is their position for its set and shown. */
    final List<Placed> lights = new ArrayList<>();
    final List<Placed> flashes = new ArrayList<>();
    LightPriority priority;
    PoseSource pose;
    /** The lease's length in ticks, or 0 for none. */
    int leaseTicks;
    private int ticksLeft;
    boolean shadows;
    boolean smooth;

    /** A group as Luminel starts it, with the settings every group starts with. */
    KeptGroup(LightOwner owner) {
        this.owner = owner;
        take(GroupSettings.defaults());
    }

    /** A light of a group, or a flash, with the fade a test shows it at. */
    static final class Placed {
        final LightHandle handle;
        final KeptGroup group;
        Light light;
        /** The fade the test shows it at, or null for the kit's fade for every light. */
        Float fade;
        private int flashTicksLeft;

        private Placed(LightHandle handle, KeptGroup group, Light light, int flashTicks) {
            this.handle = handle;
            this.group = group;
            this.light = light;
            this.flashTicksLeft = flashTicks;
        }

        /** Runs a flash down a tick; whether its time is up. */
        boolean flashRunsOut() {
            return --flashTicksLeft <= 0;
        }
    }

    /** Places a light, with or without a handle, or a flash of that many ticks; a group lit anew starts its lease. */
    Placed place(LightHandle handle, Light light, int flashTicks) {
        if (empty()) {
            renew();
        }
        Placed placed = new Placed(handle, this, light, flashTicks);
        (flashTicks > 0 ? flashes : lights).add(placed);
        return placed;
    }

    /**
     * Gives each position its light and places those beyond, starting the lease over, as the group's set does; the
     * lights beyond those given are taken away and returned.
     */
    List<Placed> set(List<? extends Light> given) {
        renew();
        int keep = Math.min(lights.size(), given.size());
        for (int at = 0; at < keep; at++) {
            lights.get(at).light = given.get(at);
        }
        for (int at = keep; at < given.size(); at++) {
            place(null, given.get(at), 0);
        }
        List<Placed> beyond = List.copyOf(lights.subList(given.size(), lights.size()));
        lights.removeAll(beyond);
        return beyond;
    }

    /** The light at that position, or null where the group has none. */
    Placed at(int position) {
        return position >= 0 && position < lights.size() ? lights.get(position) : null;
    }

    /** Takes the settings given, keeping those they do not give. */
    void take(GroupSettings given) {
        if (given.priority() != null) {
            priority = given.priority();
        }
        if (given.givesPose()) {
            pose = given.pose();
        }
        if (given.leaseTicks() > 0) {
            leaseTicks = given.leaseTicks();
            renew();
        }
        if (given.shadows() != null) {
            shadows = given.shadows();
        }
        if (given.smooth() != null) {
            smooth = given.smooth();
        }
    }

    /** Starts the lease over, if there is one. */
    void renew() {
        ticksLeft = leaseTicks;
    }

    /** Runs the lease down a tick; whether it ran out with lights or flashes placed. */
    boolean leaseRunsOut() {
        return leaseTicks > 0 && !empty() && --ticksLeft <= 0;
    }

    boolean empty() {
        return lights.isEmpty() && flashes.isEmpty();
    }
}
