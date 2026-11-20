package dev.luminel.backend;

import dev.luminel.lights.DrawnLight;

/**
 * Where a backend drawing only round lights puts the points standing in for a light's stretch: evenly from end to end,
 * close enough that the stretch reads as one light rather than a string of beads, but never more than
 * {@link #MOST_POINTS}.
 */
public final class StretchPoints {
    /** The most points one light becomes, however long its stretch and short its reach. */
    public static final int MOST_POINTS = 16;
    /** How far apart the points are at most, as a share of the light's reach. */
    static final double SPACING_OF_REACH = 0.5;

    private StretchPoints() {
    }

    /** How many points stand in for that light: one for a point light, both ends and enough between for a stretch. */
    public static int count(DrawnLight light) {
        double dx = light.x2() - light.x1();
        double dy = light.y2() - light.y1();
        double dz = light.z2() - light.z1();
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length == 0) {
            return 1;
        }
        int gaps = (int) Math.ceil(length / (light.reach() * SPACING_OF_REACH));
        return Math.min(gaps + 1, MOST_POINTS);
    }

    /** How far along the stretch the {@code index}th of {@code count} points lies, from 0 at the first end to 1. */
    public static double share(int index, int count) {
        return count == 1 ? 0 : (double) index / (count - 1);
    }

    /** Writes where the {@code index}th of {@code count} points goes, from the first end, into {@code at}: x, y, z. */
    public static void place(DrawnLight light, int index, int count, double[] at) {
        double share = share(index, count);
        at[0] = light.x1() + (light.x2() - light.x1()) * share;
        at[1] = light.y1() + (light.y2() - light.y1()) * share;
        at[2] = light.z1() + (light.z2() - light.z1()) * share;
    }
}
