package dev.luminel.render;

import dev.luminel.lights.DrawnLight;

/**
 * A white spot light as a backend is handed it, its cone's half-angles in radians, or open for a light without one,
 * how strongly its beam shows in the air, how wide its lens is and its falloff.
 */
record TestSpot(double x1, double y1, double z1, double facingX, double facingY, double facingZ, float reach,
    float coneInner, float coneOuter, float haze, float lens, float falloff) implements DrawnLight {
    TestSpot(double x1, double y1, double z1, double facingX, double facingY, double facingZ, float reach,
        float coneInner, float coneOuter, float haze) {
        this(x1, y1, z1, facingX, facingY, facingZ, reach, coneInner, coneOuter, haze, 0F, 1F);
    }

    @Override
    public double x2() {
        return x1;
    }

    @Override
    public double y2() {
        return y1;
    }

    @Override
    public double z2() {
        return z1;
    }

    @Override
    public int color() {
        return 0xFFFFFF;
    }

    @Override
    public float intensity() {
        return 1F;
    }

    @Override
    public boolean hasFacing() {
        return facingX != 0 || facingY != 0 || facingZ != 0;
    }

    @Override
    public float fade() {
        return 1F;
    }

    @Override
    public boolean shadows() {
        return true;
    }
}
