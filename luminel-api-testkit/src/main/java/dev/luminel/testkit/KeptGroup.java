package dev.luminel.testkit;

import dev.luminel.api.Light;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightKey;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LightState;
import dev.luminel.api.PoseSource;
import dev.luminel.api.engine.GroupSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the kit holds of a group: lights by index or by key, flashes, settings (Luminel's defaults where not given) and
 * lease. Its sets and lease copy Luminel's registry, which a test in Luminel's build holds it to.
 */
final class KeptGroup {
    final LightOwner owner;
    /** The group's lights in the order placed, which is their index for its set and visibility. */
    final List<Placed> lights = new ArrayList<>();
    final List<Placed> flashes = new ArrayList<>();
    /** Its lights given by key, by their keys: every light of a group given its lights so, none otherwise. */
    final Map<Object, Placed> byKey = new HashMap<>();
    /** Its lights taken away by key waiting under their keys while it shares none. */
    final Map<Object, Placed> waiting = new HashMap<>();
    /** How many sets by key it has had, the last of which each light it gave is stamped with. */
    int keyedSets;
    LightPriority priority;
    PoseSource pose;
    /** The lease's length in ticks, or 0 for none. */
    int leaseTicks;
    private int ticksLeft;
    boolean shadows;
    boolean smooth;
    boolean shareKeys;

    /** A group as Luminel starts it, with the settings every group starts with. */
    KeptGroup(LightOwner owner) {
        this.owner = owner;
        take(GroupSettings.defaults());
    }

    /** A light of a group, or a flash, with the visibility a test shows it at. */
    static final class Placed {
        final LightHandle handle;
        /** Its group: the one it was placed in, or the one that took it from those waiting under its key. */
        KeptGroup group;
        Light light;
        /** The visibility the test shows it at, or null for the kit's for every light. */
        Float visibility;
        /** The state a test says it fared in, or null for the kit's, by its visibility. */
        LightState state;
        /** Whether a test says it was in sight, or null for the kit's, by its state. */
        Boolean inSight;
        /** Whether a frame has passed since it was placed, before which it is {@code NEW}. */
        boolean framed;
        /** Whether a frame has drawn it since it was placed, from which it shows. */
        boolean seen;
        private int flashTicksLeft;
        /** The key it was given by, or null; the group's set by key that last gave it, and the one that took it. */
        Object key;
        int keyedSet;
        int continuedAt;
        /** The lights it waits among under its key once taken away, or null, and the ticks it waits yet. */
        Map<Object, Placed> waitingIn;
        int waitTicksLeft;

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

        /** Runs a light waiting under its key down a tick; whether it no longer waits, taken or its time up. */
        boolean waitRunsOut() {
            if (waitingIn != null && --waitTicksLeft <= 0) {
                waitingIn.remove(key, this);
                waitingIn = null;
            }
            return waitingIn == null;
        }
    }

    /** Places a light, with or without a handle, or a flash of that many ticks, starting the lease over. */
    Placed place(LightHandle handle, Light light, int flashTicks) {
        renew();
        Placed placed = new Placed(handle, this, light, flashTicks);
        (flashTicks > 0 ? flashes : lights).add(placed);
        return placed;
    }

    /**
     * Gives each index its light and places those beyond, starting the lease over, as the group's set does; the
     * lights beyond those given are taken away.
     */
    void set(List<? extends Light> given) {
        renew();
        int keep = Math.min(lights.size(), given.size());
        for (int at = 0; at < keep; at++) {
            lights.get(at).light = given.get(at);
        }
        for (int at = keep; at < given.size(); at++) {
            place(null, given.get(at), 0);
        }
        lights.subList(Math.min(given.size(), lights.size()), lights.size()).clear();
    }

    /** The light at that index, or null where the group has none. */
    Placed at(int index) {
        return index >= 0 && index < lights.size() ? lights.get(index) : null;
    }

    /**
     * Whether a light of the other group may pass to this one by that key: alike in shadows and in following a pose or
     * not, and by a place ({@link LightKey}) only under the same pose.
     */
    boolean alike(KeptGroup other, Object key) {
        return shadows == other.shadows && (pose == null) == (other.pose == null)
            && (!(key instanceof LightKey) || pose == other.pose);
    }

    /** Takes the settings given, keeping those they do not give. */
    void take(GroupSettings given) {
        if (given.priority() != null) {
            priority = given.priority();
        }
        if (given.givesPose()) {
            pose = given.pose();
        }
        if (given.leaseTicks() != null) {
            leaseTicks = given.leaseTicks();
            renew();
        }
        if (given.shadows() != null) {
            shadows = given.shadows();
        }
        if (given.smooth() != null) {
            smooth = given.smooth();
        }
        if (given.shareKeys() != null) {
            shareKeys = given.shareKeys();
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
