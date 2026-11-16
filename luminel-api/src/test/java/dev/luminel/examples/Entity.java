package dev.luminel.examples;

/**
 * A stand-in for Minecraft's entity, with the members the examples read, named as the game names them: where it was
 * last tick ({@code xo}, {@code yo}, {@code zo}), where it is now, how high its eyes are, which way it looks this
 * frame and whether it is gone.
 */
class Entity {
    /** How high a standing player's eyes are over its feet, in blocks, as the game has it. */
    private static final float PLAYER_EYE_HEIGHT = 1.62F;

    public double xo;
    public double yo;
    public double zo;
    private double x;
    private double y;
    private double z;
    /** Which way it looks, in degrees as the game counts them: its turn about the vertical, and how far down. */
    private float yRot;
    private float xRot;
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

    public final float getEyeHeight() {
        return PLAYER_EYE_HEIGHT;
    }

    /** Its turn about the vertical this frame; the game's interpolates between ticks, this one holds still. */
    public float getViewYRot(float partialTick) {
        return yRot;
    }

    /** How far down it looks this frame, up being negative; held still, as {@link #getViewYRot} is. */
    public float getViewXRot(float partialTick) {
        return xRot;
    }

    public final boolean isRemoved() {
        return removed;
    }

    /** Takes it out of its level. */
    void remove() {
        removed = true;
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

    /** Turns it to look the way given, in degrees as the game counts them. */
    void turnTo(float turn, float down) {
        yRot = turn;
        xRot = down;
    }
}
