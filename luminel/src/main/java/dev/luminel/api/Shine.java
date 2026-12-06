package dev.luminel.api;

/**
 * How a light shines, whatever its kind: color, intensity, reach, facing and standing in, each checked as set, so
 * every kind keeps the same rules.
 */
final class Shine {
    /** A new light's shine. */
    static final Shine DEFAULT = new Shine(Light.DEFAULT_COLOR, Light.DEFAULT_INTENSITY, Light.DEFAULT_REACH, 0, 0, 0,
        false);
    /** The bits of a color that count, 0xRRGGBB; an alpha above them is dropped. */
    private static final int RGB = 0xFFFFFF;

    final int color;
    final float intensity;
    final float reach;
    /** The facing normal, of unit length, or all zero when the light faces every way. */
    final double facingX;
    final double facingY;
    final double facingZ;
    /** See {@link Light#standingIn}. */
    final boolean standsIn;

    private Shine(int color, float intensity, float reach, double facingX, double facingY, double facingZ,
        boolean standsIn) {
        this.color = color;
        this.intensity = intensity;
        this.reach = reach;
        this.facingX = facingX;
        this.facingY = facingY;
        this.facingZ = facingZ;
        this.standsIn = standsIn;
    }

    Shine color(int rgb) {
        return new Shine(rgb(rgb), intensity, reach, facingX, facingY, facingZ, standsIn);
    }

    /** A color as kept, 0xRRGGBB, whatever was above those bits dropped. */
    static int rgb(int value) {
        return value & RGB;
    }

    Shine intensity(float value) {
        if (Float.isNaN(value)) {
            throw new IllegalArgumentException("A light's intensity is a number from 0 to 1, not NaN");
        }
        return new Shine(color, Math.min(Math.max(value, 0F), 1F), reach, facingX, facingY, facingZ, standsIn);
    }

    Shine reach(float blocks) {
        if (!(blocks > 0F)) {
            throw new IllegalArgumentException("A light's reach is a positive number of blocks, not " + blocks);
        }
        return new Shine(color, intensity, Math.min(blocks, Light.MAX_REACH), facingX, facingY, facingZ,
            standsIn);
    }

    Shine facing(double nx, double ny, double nz) {
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (!(length > 0) || !Double.isFinite(length)) {
            throw new IllegalArgumentException("A light's facing is a direction, not " + nx + " " + ny + " " + nz);
        }
        return new Shine(color, intensity, reach, nx / length, ny / length, nz / length, standsIn);
    }

    Shine standingIn(boolean stands) {
        return stands == standsIn ? this : new Shine(color, intensity, reach, facingX, facingY, facingZ, stands);
    }

    boolean faces() {
        return facingX != 0 || facingY != 0 || facingZ != 0;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Shine shine && color == shine.color
            && Float.compare(intensity, shine.intensity) == 0 && Float.compare(reach, shine.reach) == 0
            && Double.compare(facingX, shine.facingX) == 0 && Double.compare(facingY, shine.facingY) == 0
            && Double.compare(facingZ, shine.facingZ) == 0 && standsIn == shine.standsIn;
    }

    @Override
    public int hashCode() {
        int hash = Integer.hashCode(color);
        hash = 31 * hash + Float.hashCode(intensity);
        hash = 31 * hash + Float.hashCode(reach);
        hash = 31 * hash + Double.hashCode(facingX);
        hash = 31 * hash + Double.hashCode(facingY);
        hash = 31 * hash + Double.hashCode(facingZ);
        return 31 * hash + Boolean.hashCode(standsIn);
    }

    @Override
    public String toString() {
        return toString(color);
    }

    /** As {@link #toString()}, for a light whose color runs to {@code endColor} along it, unless that is the same. */
    String toString(int endColor) {
        String colors = String.format("#%06X", color) + (endColor == color ? "" : String.format(" to #%06X",
            endColor));
        String facing = faces() ? ", facing " + facingX + " " + facingY + " " + facingZ : "";
        return colors + ", intensity " + intensity + ", reach " + reach + facing + (standsIn ? ", standing in" : "");
    }
}
