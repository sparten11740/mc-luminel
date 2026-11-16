package dev.luminel.api;

/**
 * How a light shines, whatever its kind: its colour, intensity, reach and facing, each checked as it is set, and
 * whether it stands in for its block's game light. Every light holds one, apart from where the light is, so that every
 * kind of light keeps the same rules.
 */
final class Shine {
    /** A new light's shine: white, at full intensity, reaching {@link Light#DEFAULT_REACH}, facing every way. */
    static final Shine DEFAULT = new Shine(Light.DEFAULT_COLOUR, Light.DEFAULT_INTENSITY, Light.DEFAULT_REACH, 0, 0, 0,
        false);
    /** The bits of a colour that count, 0xRRGGBB: whatever is above them, such as an alpha, is dropped. */
    private static final int RGB = 0xFFFFFF;

    final int colour;
    final float intensity;
    final float reach;
    /** The facing normal, of unit length, or all zero when the light faces every way. */
    final double facingX;
    final double facingY;
    final double facingZ;
    /** Whether the light stands in for the game light of the blocks it lies in ({@link Light#standingIn}). */
    final boolean standsIn;

    private Shine(int colour, float intensity, float reach, double facingX, double facingY, double facingZ,
        boolean standsIn) {
        this.colour = colour;
        this.intensity = intensity;
        this.reach = reach;
        this.facingX = facingX;
        this.facingY = facingY;
        this.facingZ = facingZ;
        this.standsIn = standsIn;
    }

    Shine colour(int rgb) {
        return new Shine(rgb & RGB, intensity, reach, facingX, facingY, facingZ, standsIn);
    }

    Shine intensity(float value) {
        if (Float.isNaN(value)) {
            throw new IllegalArgumentException("A light's intensity is a number from 0 to 1, not NaN");
        }
        return new Shine(colour, Math.min(Math.max(value, 0F), 1F), reach, facingX, facingY, facingZ, standsIn);
    }

    Shine reach(float blocks) {
        if (!(blocks > 0F)) {
            throw new IllegalArgumentException("A light's reach is a positive number of blocks, not " + blocks);
        }
        return new Shine(colour, intensity, Math.min(blocks, Light.MAX_REACH), facingX, facingY, facingZ,
            standsIn);
    }

    Shine facing(double nx, double ny, double nz) {
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (!(length > 0) || !Double.isFinite(length)) {
            throw new IllegalArgumentException("A light's facing is a direction, not " + nx + " " + ny + " " + nz);
        }
        return new Shine(colour, intensity, reach, nx / length, ny / length, nz / length, standsIn);
    }

    Shine standingIn(boolean stands) {
        return stands == standsIn ? this : new Shine(colour, intensity, reach, facingX, facingY, facingZ, stands);
    }

    boolean faces() {
        return facingX != 0 || facingY != 0 || facingZ != 0;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Shine shine && colour == shine.colour
            && Float.compare(intensity, shine.intensity) == 0 && Float.compare(reach, shine.reach) == 0
            && Double.compare(facingX, shine.facingX) == 0 && Double.compare(facingY, shine.facingY) == 0
            && Double.compare(facingZ, shine.facingZ) == 0 && standsIn == shine.standsIn;
    }

    @Override
    public int hashCode() {
        int hash = Integer.hashCode(colour);
        hash = 31 * hash + Float.hashCode(intensity);
        hash = 31 * hash + Float.hashCode(reach);
        hash = 31 * hash + Double.hashCode(facingX);
        hash = 31 * hash + Double.hashCode(facingY);
        hash = 31 * hash + Double.hashCode(facingZ);
        return 31 * hash + Boolean.hashCode(standsIn);
    }

    @Override
    public String toString() {
        String facing = faces() ? ", facing " + facingX + " " + facingY + " " + facingZ : "";
        return String.format("#%06X", colour) + ", intensity " + intensity + ", reach " + reach + facing
            + (standsIn ? ", standing in" : "");
    }
}
