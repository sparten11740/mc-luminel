package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import java.util.List;

/**
 * The boxes a frame's lights reach through, each light's stretch where the frame draws it grown by its reach, and the
 * box holding them all: for whether something drawn in a box may take any of their light, as the second pass asks of
 * what is drawn before it.
 */
public final class Reaches {
    /** Each light's box, six numbers a light: least x, y and z, then most. */
    private final double[] boxes;
    /** The box holding every light's: least x, y and z, then most. */
    private final double[] all = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE,
        -Double.MAX_VALUE, -Double.MAX_VALUE};

    private Reaches(List<? extends DrawnLight> lights, LightBlocks.Ends drawnAt) {
        boxes = new double[lights.size() * 6];
        double[] ends = new double[6];
        for (int at = 0; at < lights.size(); at++) {
            DrawnLight light = lights.get(at);
            drawnAt.into(light, ends);
            double reach = light.reach();
            int box = at * 6;
            boxes[box] = Math.min(ends[0], ends[3]) - reach;
            boxes[box + 1] = Math.min(ends[1], ends[4]) - reach;
            boxes[box + 2] = Math.min(ends[2], ends[5]) - reach;
            boxes[box + 3] = Math.max(ends[0], ends[3]) + reach;
            boxes[box + 4] = Math.max(ends[1], ends[4]) + reach;
            boxes[box + 5] = Math.max(ends[2], ends[5]) + reach;
            for (int axis = 0; axis < 3; axis++) {
                all[axis] = Math.min(all[axis], boxes[box + axis]);
                all[axis + 3] = Math.max(all[axis + 3], boxes[box + axis + 3]);
            }
        }
    }

    /** The boxes those lights reach through, each where {@code ends} draws it. */
    public static Reaches of(List<? extends DrawnLight> lights, LightBlocks.Ends ends) {
        return new Reaches(lights, ends);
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
        for (int box = 0; box < boxes.length; box += 6) {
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
