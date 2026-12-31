package dev.luminel.api;

import java.util.Objects;

/**
 * How a light shines, whatever its kind: color, intensity, reach, facing, standing in, its share of its blocks' light,
 * its stand-in box, smoothing, the lights it counts as and its falloff, each checked as set, so every kind keeps the
 * same rules.
 */
final class Shine {
    /** A new light's shine. */
    static final Shine DEFAULT = new Shine(Light.DEFAULT_COLOR, Light.DEFAULT_INTENSITY, Light.DEFAULT_REACH, 0, 0, 0,
        false, 1F, true, null, 1F, 1F);
    /** The bits of a color that count, 0xRRGGBB; an alpha above them is dropped. */
    private static final int RGB = 0xFFFFFF;

    final int color;
    final float intensity;
    final float reach;
    /** The facing normal, of unit length, or all zero when the light faces every way. */
    final double facingX;
    final double facingY;
    final double facingZ;
    /** See {@link Light#standsIn(boolean)}. */
    final boolean standsIn;
    /** See {@link Light#standInShare(float)}. */
    final float share;
    /** Whether its color and intensity ease while its group is smooth ({@link Light#smooth(boolean)}). */
    final boolean smooth;
    /** See {@link Light#standInBox(BlockBox)}; null for none. */
    final BlockBox box;
    /** See {@link Light#countsAs(float)}. */
    final float count;
    /** See {@link PointLight#falloff(float)}; 1 for a segment. */
    final float falloff;

    private Shine(int color, float intensity, float reach, double facingX, double facingY, double facingZ,
        boolean standsIn, float share, boolean smooth, BlockBox box, float count, float falloff) {
        this.color = color;
        this.intensity = intensity;
        this.reach = reach;
        this.facingX = facingX;
        this.facingY = facingY;
        this.facingZ = facingZ;
        this.standsIn = standsIn;
        this.share = share;
        this.smooth = smooth;
        this.box = box;
        this.count = count;
        this.falloff = falloff;
    }

    Shine color(int rgb) {
        return new Shine(rgb(rgb), intensity, reach, facingX, facingY, facingZ, standsIn, share, smooth, box, count,
            falloff);
    }

    /** A color as kept, 0xRRGGBB, whatever was above those bits dropped. */
    static int rgb(int value) {
        return value & RGB;
    }

    Shine intensity(float value) {
        return new Shine(color, held(finite(value, "intensity"), 0F, 1F), reach, facingX, facingY, facingZ, standsIn,
            share, smooth, box, count, falloff);
    }

    Shine reach(float blocks) {
        return reach(blocks, Light.MAX_REACH);
    }

    Shine reach(float blocks, float most) {
        return new Shine(color, intensity, held(finite(blocks, "reach"), 0F, most), facingX, facingY,
            facingZ, standsIn, share, smooth, box, count, falloff);
    }

    /** Facing the direction given, of any length; none faces every way. */
    Shine facing(double nx, double ny, double nz) {
        double[] way = unit(nx, ny, nz, "facing");
        return way == null
            ? new Shine(color, intensity, reach, 0, 0, 0, standsIn, share, smooth, box, count, falloff)
            : new Shine(color, intensity, reach, way[0], way[1], way[2], standsIn, share, smooth, box, count,
                falloff);
    }

    /** A direction given, made unit length, or null for none, refused unless finite, {@code what} naming it. */
    static double[] unit(double nx, double ny, double nz, String what) {
        if (!Double.isFinite(nx) || !Double.isFinite(ny) || !Double.isFinite(nz)) {
            throw new IllegalArgumentException("A light's " + what + " is a finite direction, not " + nx + " " + ny
                + " " + nz);
        }
        // Scaled by its largest part first, so no length overflows or vanishes; + 0.0 turns a -0.0 into 0.0.
        double largest = Math.max(Math.abs(nx), Math.max(Math.abs(ny), Math.abs(nz)));
        if (largest == 0) {
            return null;
        }
        double x = nx / largest;
        double y = ny / largest;
        double z = nz / largest;
        double length = Math.sqrt(x * x + y * y + z * z);
        return new double[] {x / length + 0.0, y / length + 0.0, z / length + 0.0};
    }

    /** Aimed the way given, of any length; none keeps the aim. */
    Shine aim(double dx, double dy, double dz) {
        Shine aimed = facing(dx, dy, dz);
        return aimed.faces() ? aimed : this;
    }

    Shine standsIn(boolean stands) {
        return stands == standsIn ? this : new Shine(color, intensity, reach, facingX, facingY, facingZ, stands,
            share, smooth, box, count, falloff);
    }

    Shine smooth(boolean on) {
        return on == smooth ? this : new Shine(color, intensity, reach, facingX, facingY, facingZ, standsIn, share,
            on, box, count, falloff);
    }

    Shine share(float value) {
        return new Shine(color, intensity, reach, facingX, facingY, facingZ, standsIn,
            held(finite(value, "share of its blocks' light"), 0F, 1F), smooth, box, count, falloff);
    }

    Shine box(BlockBox given) {
        return Objects.equals(given, box) ? this : new Shine(color, intensity, reach, facingX, facingY,
            facingZ, standsIn, share, smooth, given, count, falloff);
    }

    Shine count(float lights) {
        return new Shine(color, intensity, reach, facingX, facingY, facingZ, standsIn, share, smooth, box,
            held(finite(lights, "count"), 1F, Light.MAX_COUNT), falloff);
    }

    Shine falloff(float value) {
        return new Shine(color, intensity, reach, facingX, facingY, facingZ, standsIn, share, smooth, box, count,
            held(finite(value, "falloff"), 0F, 1F));
    }

    /** A value as given, refused unless finite, {@code what} naming it. */
    static float finite(float value, String what) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("A light's " + what + " is a finite number, not " + value);
        }
        return value;
    }

    /** A value held to the least and the most, -0 held as 0. */
    private static float held(float value, float least, float most) {
        return Math.min(Math.max(value, least), most);
    }

    boolean faces() {
        return facingX != 0 || facingY != 0 || facingZ != 0;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Shine shine && color == shine.color
            && Float.compare(intensity, shine.intensity) == 0 && Float.compare(reach, shine.reach) == 0
            && Double.compare(facingX, shine.facingX) == 0 && Double.compare(facingY, shine.facingY) == 0
            && Double.compare(facingZ, shine.facingZ) == 0 && standsIn == shine.standsIn
            && Float.compare(share, shine.share) == 0 && smooth == shine.smooth && Objects.equals(box, shine.box)
            && Float.compare(count, shine.count) == 0 && Float.compare(falloff, shine.falloff) == 0;
    }

    @Override
    public int hashCode() {
        int hash = Integer.hashCode(color);
        hash = 31 * hash + Float.hashCode(intensity);
        hash = 31 * hash + Float.hashCode(reach);
        hash = 31 * hash + Double.hashCode(facingX);
        hash = 31 * hash + Double.hashCode(facingY);
        hash = 31 * hash + Double.hashCode(facingZ);
        hash = 31 * hash + Boolean.hashCode(standsIn);
        hash = 31 * hash + Float.hashCode(share);
        hash = 31 * hash + Boolean.hashCode(smooth);
        hash = 31 * hash + Objects.hashCode(box);
        hash = 31 * hash + Float.hashCode(count);
        return 31 * hash + Float.hashCode(falloff);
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
        return colors + ", intensity " + intensity + ", reach " + reach + facing + (standsIn ? ", standing in" : "")
            + (share == 1F ? "" : ", share " + share) + (box == null ? "" : ", box " + box)
            + (smooth ? "" : ", not smooth") + (count == 1F ? "" : ", counts as " + count)
            + (falloff == 1F ? "" : ", falloff " + falloff);
    }
}
