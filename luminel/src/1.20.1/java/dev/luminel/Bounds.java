package dev.luminel;

/** Java 17 equivalents of the Math.clamp overloads used with fixed, ordered bounds. */
public final class Bounds {
    private Bounds() {
    }

    public static int clamp(long value, int low, int high) {
        return (int) Math.min(high, Math.max(low, value));
    }

    public static float clamp(float value, float low, float high) {
        return Math.min(high, Math.max(low, value));
    }

    public static double clamp(double value, double low, double high) {
        return Math.min(high, Math.max(low, value));
    }
}
