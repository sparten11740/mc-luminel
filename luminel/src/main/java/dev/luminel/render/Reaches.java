package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import java.util.Arrays;
import java.util.List;

/**
 * The boxes a frame's lights reach through, each light's stretch where the frame draws it, with any stand-in box
 * ({@link DrawnLight#spanned}), grown by its reach, and the box holding them all: for whether something drawn in a box
 * may take any of their light, as the second pass asks of what is drawn before it.
 */
public final class Reaches {
    /** Each light's box, six numbers a light: least x, y and z, then most; those of the lights taken alone counted. */
    private double[] boxes = new double[0];
    private int used;
    /** The box holding every light's: least x, y and z, then most. */
    private final double[] all = new double[6];
    private final double[] ends = new double[6];
    private final double[] spanned = new double[6];

    /** The boxes those lights reach through, each where {@code ends} draws it. */
    public static Reaches of(List<? extends DrawnLight> lights, LightBlocks.Ends ends) {
        return new Reaches().take(lights, ends);
    }

    /** Takes the boxes of a frame's lights, each where {@code drawnAt} draws it, in place of those before; itself. */
    public Reaches take(List<? extends DrawnLight> lights, LightBlocks.Ends drawnAt) {
        used = lights.size() * 6;
        if (boxes.length < used) {
            boxes = new double[used];
        }
        Arrays.fill(all, 0, 3, Double.MAX_VALUE);
        Arrays.fill(all, 3, 6, -Double.MAX_VALUE);
        for (int at = 0; at < lights.size(); at++) {
            DrawnLight light = lights.get(at);
            drawnAt.into(light, ends);
            light.spanned(ends, spanned);
            double reach = light.reach();
            int box = at * 6;
            for (int axis = 0; axis < 3; axis++) {
                boxes[box + axis] = spanned[axis] - reach;
                boxes[box + axis + 3] = spanned[axis + 3] + reach;
            }
            for (int axis = 0; axis < 3; axis++) {
                all[axis] = Math.min(all[axis], boxes[box + axis]);
                all[axis + 3] = Math.max(all[axis + 3], boxes[box + axis + 3]);
            }
        }
        return this;
    }

    /** The box holding every light's box: least x, y and z, then most; inside out for no light. */
    public double[] all() {
        return all.clone();
    }

    /** Whether a box, given by its least x, y and z, then most, meets or touches any light's box. */
    public boolean meet(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if (!touch(all, 0, minX, minY, minZ, maxX, maxY, maxZ)) {
            return false;
        }
        for (int box = 0; box < used; box += 6) {
            if (touch(boxes, box, minX, minY, minZ, maxX, maxY, maxZ)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the box at {@code at} in {@code boxes} meets or touches the one given. */
    private static boolean touch(double[] boxes, int at, double minX, double minY, double minZ, double maxX,
        double maxY, double maxZ) {
        return minX <= boxes[at + 3] && maxX >= boxes[at] && minY <= boxes[at + 4] && maxY >= boxes[at + 1]
            && minZ <= boxes[at + 5] && maxZ >= boxes[at + 2];
    }
}
