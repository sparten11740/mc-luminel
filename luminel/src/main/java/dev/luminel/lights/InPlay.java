package dev.luminel.lights;

import dev.luminel.api.LightOwner;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The lights each frame looks at: every light placed, but of an owner past {@link LightRegistry#MOST_LIGHTS_PER_OWNER}
 * only its nearest the camera, the rest set aside, so a frame's work stays bounded however many lights a mod places.
 * The choice is made again as the camera moves or the owner's count changes, at most every
 * {@link #CHOSEN_AGAIN_TICKS} and at least every {@link #CHOSEN_ANYWAY_TICKS}.
 */
final class InPlay {
    /** The least time between two choices of an owner's lights in play, in client ticks. */
    static final int CHOSEN_AGAIN_TICKS = 10;
    /** How far the camera moves, in blocks, before an owner's lights in play are chosen again. */
    static final double CHOSEN_AGAIN_BLOCKS = 4;
    /** The longest time between two choices, in client ticks, so lights that move are seen to. */
    static final int CHOSEN_ANYWAY_TICKS = 40;

    /** The lit groups with a light in play, which each frame walks, in the order they came into play. */
    private final Set<Group> groups = new LinkedHashSet<>();
    /** The groups following a pose whose lights a choice has placed, so that each pose is asked once. */
    private final Set<Group> posed = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Scratch for a choice: each light's square distance, whether it was set aside, and room for quickselect. */
    private double[] distances = new double[0];
    private boolean[] wereAside = new boolean[0];
    private double[] work = new double[0];

    /** The lit groups with a light in play, which each frame walks. */
    Collection<Group> groups() {
        return groups;
    }

    /**
     * Notes a light just placed: in play while its owner is within its cap or before any frame, else only if it lies
     * no farther from the last camera, {@code view}, than the farthest light the owner's last choice kept.
     */
    void placed(LightRegistry.Tally tally, PlacedLight light, Viewpoint view) {
        light.ownerAt = tally.placed.size();
        tally.placed.add(light);
        boolean within = tally.placed.size() <= LightRegistry.MOST_LIGHTS_PER_OWNER;
        light.setAside = !within && view != null
            && !(light.distanceSquaredTo(view.x(), view.y(), view.z()) <= tally.farthestSquared);
        tally.someSetAside |= light.setAside;
        if (!light.setAside) {
            play(light);
        }
    }

    /** Forgets a light taken away from its group. */
    void forget(LightRegistry.Tally tally, PlacedLight light) {
        PlacedLight last = tally.placed.remove(tally.placed.size() - 1);
        if (last != light) {
            tally.placed.set(light.ownerAt, last);
            last.ownerAt = light.ownerAt;
        }
        light.ownerAt = -1;
        if (!light.setAside) {
            stopPlaying(light);
        }
    }

    /** Chooses again, where due, the lights in play of each owner past its cap or with lights set aside. */
    void chooseAgain(Map<LightOwner, LightRegistry.Tally> tallies, Viewpoint view, Ships ships, long tick) {
        for (LightRegistry.Tally tally : tallies.values()) {
            if (due(tally, view, tick)) {
                choose(tally, view, ships);
                tally.chosenAt = tick;
                tally.lightsChosenFrom = tally.placed.size();
                tally.chosenX = view.x();
                tally.chosenY = view.y();
                tally.chosenZ = view.z();
            }
        }
    }

    /** Whether an owner's lights in play are due a choice; at once for one back within its cap with lights aside. */
    private static boolean due(LightRegistry.Tally tally, Viewpoint view, long tick) {
        int lights = tally.placed.size();
        if (lights <= LightRegistry.MOST_LIGHTS_PER_OWNER) {
            return tally.someSetAside;
        }
        long since = tick - tally.chosenAt;
        if (since < CHOSEN_AGAIN_TICKS) {
            return false;
        }
        double dx = view.x() - tally.chosenX;
        double dy = view.y() - tally.chosenY;
        double dz = view.z() - tally.chosenZ;
        boolean moved = dx * dx + dy * dy + dz * dz >= CHOSEN_AGAIN_BLOCKS * CHOSEN_AGAIN_BLOCKS;
        return moved || lights != tally.lightsChosenFrom || since >= CHOSEN_ANYWAY_TICKS;
    }

    /** Keeps the owner's nearest lights in play, setting the rest aside. */
    private void choose(LightRegistry.Tally tally, Viewpoint view, Ships ships) {
        List<PlacedLight> lights = tally.placed;
        int count = lights.size();
        if (distances.length < count) {
            distances = new double[Math.max(count, distances.length * 2)];
            wereAside = new boolean[distances.length];
            work = new double[distances.length];
        }
        posed.clear();
        for (int at = 0; at < count; at++) {
            PlacedLight light = lights.get(at);
            wereAside[at] = light.setAside;
            distances[at] = measure(light, view, ships);
        }
        posed.clear();
        int most = LightRegistry.MOST_LIGHTS_PER_OWNER;
        double farthest = Double.POSITIVE_INFINITY;
        if (count > most) {
            System.arraycopy(distances, 0, work, 0, count);
            farthest = kthSmallest(work, count, most - 1);
        }
        int nearer = 0;
        for (int at = 0; at < count; at++) {
            nearer += distances[at] < farthest ? 1 : 0;
        }
        int tiesKept = most - nearer;
        for (int at = 0; at < count; at++) {
            boolean tie = distances[at] == farthest && tiesKept-- > 0;
            boolean aside = !(distances[at] < farthest || tie);
            if (aside != wereAside[at]) {
                setAside(lights.get(at), aside);
            }
        }
        tally.farthestSquared = farthest;
        tally.someSetAside = count > most;
    }

    /** A light's square distance from the camera where the frame places it; one a pose puts nowhere is the farthest. */
    private double measure(PlacedLight light, Viewpoint view, Ships ships) {
        double distanceSquared = light.group.followsPose() ? posedDistanceSquared(light, view, ships)
            : light.distanceSquaredUnposed(view, ships);
        return Double.isNaN(distanceSquared) ? Double.POSITIVE_INFINITY : distanceSquared;
    }

    /** A posed light's square distance from the camera, its group's pose asked once a choice. */
    private double posedDistanceSquared(PlacedLight light, Viewpoint view, Ships ships) {
        if (posed.add(light.group)) {
            light.group.placeAll(view.partialTick(), ships);
        }
        return light.distanceSquaredTo(view.x(), view.y(), view.z());
    }

    /** Sets a light aside or brings it into play. */
    private void setAside(PlacedLight light, boolean aside) {
        light.setAside = aside;
        if (aside) {
            stopPlaying(light);
        } else {
            play(light);
        }
    }

    /** Adds a light to its group's lights in play. */
    private void play(PlacedLight light) {
        Group group = light.group;
        light.playingAt = group.playing.size();
        group.playing.add(light);
        if (group.playing.size() == 1) {
            groups.add(group);
        }
    }

    /** Takes a light out of its group's lights in play. */
    private void stopPlaying(PlacedLight light) {
        List<PlacedLight> playing = light.group.playing;
        PlacedLight last = playing.remove(playing.size() - 1);
        if (last != light) {
            playing.set(light.playingAt, last);
            last.playingAt = light.playingAt;
        }
        light.playingAt = -1;
        if (playing.isEmpty()) {
            groups.remove(light.group);
        }
    }

    /** The {@code k}th smallest of the first {@code count} values, from 0, by quickselect, which reorders them. */
    static double kthSmallest(double[] work, int count, int k) {
        int low = 0;
        int high = count - 1;
        while (low < high) {
            int split = partition(work, low, high);
            if (k <= split) {
                high = split;
            } else {
                low = split + 1;
            }
        }
        return work[k];
    }

    /** Hoare's partition from {@code low} to {@code high} round the median of the first, middle and last. */
    private static int partition(double[] work, int low, int high) {
        double pivot = medianOfThree(work[low], work[(low + high) >>> 1], work[high]);
        int below = low - 1;
        int above = high + 1;
        while (true) {
            do {
                below++;
            } while (work[below] < pivot);
            do {
                above--;
            } while (work[above] > pivot);
            if (below >= above) {
                return above;
            }
            swap(work, below, above);
        }
    }

    private static double medianOfThree(double a, double b, double c) {
        return Math.max(Math.min(a, b), Math.min(Math.max(a, b), c));
    }

    private static void swap(double[] work, int a, int b) {
        double kept = work[a];
        work[a] = work[b];
        work[b] = kept;
    }
}
