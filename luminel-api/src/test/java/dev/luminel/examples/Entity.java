package dev.luminel.examples;

/**
 * A stand-in for Minecraft's entity, with the members the README's example reads, named as the game names them: where
 * it was last tick ({@code xo}, {@code yo}, {@code zo}), where it is now, and whether it has been removed.
 */
class Entity {
    public double xo;
    public double yo;
    public double zo;
    private double x;
    private double y;
    private double z;
    private boolean removed;

    public final double getX() {
        return x;
    }

    public final double getY() {
        return y;
    }

    public final double getZ() {
        return z;
    }

    public final boolean isRemoved() {
        return removed;
    }

    /** A tick's move: where it was becomes its last place, and it moves to the place given. */
    void moveTo(double toX, double toY, double toZ) {
        xo = x;
        yo = y;
        zo = z;
        x = toX;
        y = toY;
        z = toZ;
    }

    void remove() {
        removed = true;
    }
}
