package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import java.util.List;

/**
 * The boxes a frame's lights reach through, each light's stretch grown by its reach, and the box holding them all: for
 * whether something drawn in a box may take any of their light, as the second pass asks of what is drawn before it.
 */
public final class Reaches {
    /** Each light's box, six numbers a light: least x, y and z, then most. */
    private final double[] boxes;
    /** The box holding every light's: least x, y and z, then most. */
    private final double[] all = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE,
        -Double.MAX_VALUE, -Double.MAX_VALUE};

    private Reaches(List<? extends DrawnLight> lights) {
        boxes = new double[lights.size() * 6];
        for (int at = 0; at < lights.size(); at++) {
            DrawnLight light = lights.get(at);
            double reach = light.reach();
            int box = at * 6;
            boxes[box] = Math.min(light.x1(), light.x2()) - reach;
            boxes[box + 1] = Math.min(light.y1(), light.y2()) - reach;
            boxes[box + 2] = Math.min(light.z1(), light.z2()) - reach;
            boxes[box + 3] = Math.max(light.x1(), light.x2()) + reach;
            boxes[box + 4] = Math.max(light.y1(), light.y2()) + reach;
            boxes[box + 5] = Math.max(light.z1(), light.z2()) + reach;
            for (int axis = 0; axis < 3; axis++) {
                all[axis] = Math.min(all[axis], boxes[box + axis]);
                all[axis + 3] = Math.max(all[axis + 3], boxes[box + axis + 3]);
            }
        }
    }

    /** The boxes those lights reach through. */
    public static Reaches of(List<? extends DrawnLight> lights) {
        return new Reaches(lights);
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
