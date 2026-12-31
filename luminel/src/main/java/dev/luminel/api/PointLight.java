package dev.luminel.api;

/**
 * Light from a single point, such as a lantern. For example,
 * {@code PointLight.at(x, y, z).color(0xFFAA33).intensity(0.8F).reach(9)}. Use {@link #facing} to light only one
 * side.
 */
@CheckReturnValue
public final class PointLight extends Light {
    private final double x;
    private final double y;
    private final double z;

    private PointLight(double x, double y, double z, Shine shine) {
        super(shine);
        this.x = x;
        this.y = y;
        this.z = z;
    }

    /** Creates a full-strength white light shining in all directions at a finite position in blocks. */
    public static PointLight at(double x, double y, double z) {
        return new PointLight(coordinate(x), coordinate(y), coordinate(z), Shine.DEFAULT);
    }

    /** Returns the X coordinate in blocks. */
    public double x() {
        return x;
    }

    /** Returns the Y coordinate in blocks. */
    public double y() {
        return y;
    }

    /** Returns the Z coordinate in blocks. */
    public double z() {
        return z;
    }

    /** Returns a copy at a new position in blocks. Coordinates must be finite. */
    public PointLight movedTo(double x, double y, double z) {
        return new PointLight(coordinate(x), coordinate(y), coordinate(z), shine());
    }

    @Override
    public PointLight color(int rgb) {
        return new PointLight(x, y, z, shine().color(rgb));
    }

    @Override
    public PointLight intensity(float intensity) {
        return new PointLight(x, y, z, shine().intensity(intensity));
    }

    @Override
    public PointLight reach(float blocks) {
        return new PointLight(x, y, z, shine().reach(blocks));
    }

    /**
     * Restricts light to the space in front of this direction. The vector is normalized. Pass three zeros to shine
     * in all directions again. Components must be finite.
     */
    public PointLight facing(double nx, double ny, double nz) {
        return new PointLight(x, y, z, shine().facing(nx, ny, nz));
    }

    /** Whether a direction limits the lit side. */
    public boolean hasFacing() {
        return shine().faces();
    }

    /** Returns the X component of the unit facing vector, or zero for an unrestricted light. */
    public double facingX() {
        return shine().facingX;
    }

    /** Returns the Y component of the unit facing vector, or zero for an unrestricted light. */
    public double facingY() {
        return shine().facingY;
    }

    /** Returns the Z component of the unit facing vector, or zero for an unrestricted light. */
    public double facingZ() {
        return shine().facingZ;
    }

    /**
     * Sets how much the light dims on the way to its reach, from 0 (gentlest) to 1. Halfway to the reach, a falloff of
     * 1 leaves 11% of the light, 0.5 leaves 25% and 0 leaves 56%. At the light itself and at its reach nothing changes,
     * except that Veil makes the whole light brighter. If you raised {@link #countsAs(float)} to light the far end,
     * lower it again, or the light looks washed out.
     *
     * <p>Initially 1. Clamped to 0 through 1. Must be finite. A lower falloff raises the light's ranking. Smoothing
     * applies as for intensity. Changing it preserves the {@link LightKey}.
     */
    public PointLight falloff(float falloff) {
        return new PointLight(x, y, z, shine().falloff(falloff));
    }

    /** Returns how much the light dims on the way to its reach, initially 1. */
    public float falloff() {
        return shine().falloff;
    }

    @Override
    public PointLight standsIn(boolean standsIn) {
        return new PointLight(x, y, z, shine().standsIn(standsIn));
    }

    @Override
    public PointLight standsInFor(int level) {
        return reach(levelReach(level)).standsIn(true);
    }

    @Override
    public PointLight standInShare(float share) {
        return new PointLight(x, y, z, shine().share(share));
    }

    @Override
    public PointLight standInBox(BlockBox box) {
        return new PointLight(x, y, z, shine().box(box));
    }

    @Override
    public PointLight countsAs(float lights) {
        return new PointLight(x, y, z, shine().count(lights));
    }

    @Override
    public PointLight smooth(boolean on) {
        return new PointLight(x, y, z, shine().smooth(on));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PointLight light && Double.compare(x, light.x) == 0
            && Double.compare(y, light.y) == 0 && Double.compare(z, light.z) == 0 && shine().equals(light.shine());
    }

    @Override
    public int hashCode() {
        int hash = Double.hashCode(x);
        hash = 31 * hash + Double.hashCode(y);
        hash = 31 * hash + Double.hashCode(z);
        return 31 * hash + shine().hashCode();
    }

    @Override
    public String toString() {
        return "PointLight[" + x + " " + y + " " + z + ", " + shine() + "]";
    }
}
