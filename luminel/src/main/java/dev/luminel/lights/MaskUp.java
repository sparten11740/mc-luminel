package dev.luminel.lights;

import org.joml.Vector3d;

/** Where the top of a mask's image points, made square to the aim it is thrown along. */
final class MaskUp {
    /** The least sine between an up and the aim, of 0.01 degrees, below which the two count as one line. */
    private static final double LEAST_SINE = Math.sin(Math.toRadians(0.01));

    private MaskUp() {
    }

    /**
     * Squares {@code up}, of any length, to an aim of unit length, and makes it unit length. Along the aim it is as a
     * player facing north sees the image: up, or north for an aim straight down and south for one straight up.
     */
    static void square(Vector3d up, Vector3d aim) {
        if (across(up, aim) || across(up.set(0, 1, 0), aim)) {
            return;
        }
        across(up.set(0, 0, aim.y < 0 ? -1 : 1), aim);
    }

    /** Takes the part along the aim out of {@code up} and makes the rest unit length; false where hardly any stays. */
    private static boolean across(Vector3d up, Vector3d aim) {
        double length = up.length();
        if (!(length > 0) || !Double.isFinite(length)) {
            return false;
        }
        up.div(length);
        double along = up.dot(aim);
        up.sub(aim.x * along, aim.y * along, aim.z * along);
        double sine = up.length();
        if (sine < LEAST_SINE) {
            return false;
        }
        up.div(sine);
        return true;
    }
}
