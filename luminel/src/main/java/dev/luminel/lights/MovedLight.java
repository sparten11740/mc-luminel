package dev.luminel.lights;

import org.joml.Vector3d;

/**
 * A light at another place than it is drawn: its own ends and facing, all else read from the light it moves, as a
 * light aboard a ship is read at its place in the ship's plot, but its mask, which nobody asks one moved for. Kept and
 * set afresh, so nothing new is made each frame.
 */
public class MovedLight implements DrawnLight {
    /** The two ends, x, y, z, then x, y, z, and the facing, of unit length or zero. */
    protected final double[] ends = new double[6];
    protected final Vector3d facing = new Vector3d();
    /** The light moved. */
    protected DrawnLight light;

    /** Moves the light given to the ends given, x, y, z, then x, y, z, facing as given; itself. */
    MovedLight to(DrawnLight moved, double[] at, double facingX, double facingY, double facingZ) {
        light = moved;
        System.arraycopy(at, 0, ends, 0, ends.length);
        facing.set(facingX, facingY, facingZ);
        return this;
    }

    @Override
    public double x1() {
        return ends[0];
    }

    @Override
    public double y1() {
        return ends[1];
    }

    @Override
    public double z1() {
        return ends[2];
    }

    @Override
    public double x2() {
        return ends[3];
    }

    @Override
    public double y2() {
        return ends[4];
    }

    @Override
    public double z2() {
        return ends[5];
    }

    @Override
    public double facingX() {
        return facing.x;
    }

    @Override
    public double facingY() {
        return facing.y;
    }

    @Override
    public double facingZ() {
        return facing.z;
    }

    @Override
    public float haze() {
        return light.haze();
    }

    @Override
    public float lens() {
        return light.lens();
    }

    @Override
    public int color() {
        return light.color();
    }

    @Override
    public int endColor() {
        return light.endColor();
    }

    @Override
    public float intensity() {
        return light.intensity();
    }

    @Override
    public float blockPart() {
        return light.blockPart();
    }

    @Override
    public float countsAs() {
        return light.countsAs();
    }

    @Override
    public float reach() {
        return light.reach();
    }

    @Override
    public float falloff() {
        return light.falloff();
    }

    @Override
    public boolean hasFacing() {
        return light.hasFacing();
    }

    @Override
    public float coneInner() {
        return light.coneInner();
    }

    @Override
    public float coneOuter() {
        return light.coneOuter();
    }

    @Override
    public float fade() {
        return light.fade();
    }

    @Override
    public boolean shadows() {
        return light.shadows();
    }

    @Override
    public Ship ship() {
        return light.ship();
    }
}
