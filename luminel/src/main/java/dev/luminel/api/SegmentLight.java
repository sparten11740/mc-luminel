package dev.luminel.api;

/**
 * A straight strip of light. For a forty-block run you can place a single segment. Reach is measured from the
 * nearest point along it. Set {@link #colors} for a gradient or {@link #facing} to keep the back of a wall dark.
 *
 * <p>For example, {@code SegmentLight.between(x1, y1, z1, x2, y2, z2).color(0x33AAFF).reach(6)}.
 */
@CheckReturnValue
public final class SegmentLight extends Light {
    /** The color at the second end, 0xRRGGBB; the first end's is the shine's. */
    private final int endColor;
    private final double x1;
    private final double y1;
    private final double z1;
    private final double x2;
    private final double y2;
    private final double z2;

    private SegmentLight(double x1, double y1, double z1, double x2, double y2, double z2, Shine shine,
        int endColor) {
        super(shine);
        this.endColor = endColor;
        this.x1 = x1;
        this.y1 = y1;
        this.z1 = z1;
        this.x2 = x2;
        this.y2 = y2;
        this.z2 = z2;
    }

    /** Creates a full-strength white strip between finite endpoints in blocks. Coincident ends light like a point. */
    public static SegmentLight between(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new SegmentLight(coordinate(x1), coordinate(y1), coordinate(z1), coordinate(x2), coordinate(y2),
            coordinate(z2), Shine.DEFAULT, Shine.DEFAULT.color);
    }

    /** Returns the X coordinate of the first end in blocks. */
    public double x1() {
        return x1;
    }

    /** Returns the Y coordinate of the first end in blocks. */
    public double y1() {
        return y1;
    }

    /** Returns the Z coordinate of the first end in blocks. */
    public double z1() {
        return z1;
    }

    /** Returns the X coordinate of the second end in blocks. */
    public double x2() {
        return x2;
    }

    /** Returns the Y coordinate of the second end in blocks. */
    public double y2() {
        return y2;
    }

    /** Returns the Z coordinate of the second end in blocks. */
    public double z2() {
        return z2;
    }

    /** Returns a copy at two new endpoints in blocks. Coordinates must be finite. */
    public SegmentLight movedTo(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new SegmentLight(coordinate(x1), coordinate(y1), coordinate(z1), coordinate(x2), coordinate(y2),
            coordinate(z2), shine(), endColor);
    }

    /** The color at the first end, 0xRRGGBB: the light's one color unless it runs ({@link #colors}). */
    @Override
    public int color() {
        return super.color();
    }

    /** Returns the second end's RGB color. With a solid color it equals {@link #color()}. */
    public int endColor() {
        return endColor;
    }

    /** The same light in another color, 0xRRGGBB, at both ends; whatever is above those bits is dropped. */
    @Override
    public SegmentLight color(int rgb) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().color(rgb), Shine.rgb(rgb));
    }

    /**
     * Sets a gradient between two {@code 0xRRGGBB} colors, ignoring higher bits. Each surface gets the color at the
     * nearest point on the strip, including when standing in. The ends smooth independently. The brighter end
     * determines ranking. Veil uses the midpoint color for a one-sided strip.
     */
    public SegmentLight colors(int startRgb, int endRgb) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().color(startRgb), Shine.rgb(endRgb));
    }

    @Override
    public SegmentLight intensity(float intensity) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().intensity(intensity), endColor);
    }

    @Override
    public SegmentLight reach(float blocks) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().reach(blocks), endColor);
    }

    /**
     * Restricts light to the space in front of this direction. The vector is normalized. Pass three zeros to shine
     * in all directions again. Components must be finite.
     */
    public SegmentLight facing(double nx, double ny, double nz) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().facing(nx, ny, nz), endColor);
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

    @Override
    public SegmentLight standsIn(boolean standsIn) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().standsIn(standsIn), endColor);
    }

    @Override
    public SegmentLight standsInFor(int level) {
        return reach(levelReach(level)).standsIn(true);
    }

    @Override
    public SegmentLight standInShare(float share) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().share(share), endColor);
    }

    @Override
    public SegmentLight standInBox(BlockBox box) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().box(box), endColor);
    }

    @Override
    public SegmentLight countsAs(float lights) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().count(lights), endColor);
    }

    @Override
    public SegmentLight smooth(boolean on) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().smooth(on), endColor);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SegmentLight light && Double.compare(x1, light.x1) == 0
            && Double.compare(y1, light.y1) == 0 && Double.compare(z1, light.z1) == 0
            && Double.compare(x2, light.x2) == 0 && Double.compare(y2, light.y2) == 0
            && Double.compare(z2, light.z2) == 0 && endColor == light.endColor && shine().equals(light.shine());
    }

    @Override
    public int hashCode() {
        int hash = Double.hashCode(x1);
        hash = 31 * hash + Double.hashCode(y1);
        hash = 31 * hash + Double.hashCode(z1);
        hash = 31 * hash + Double.hashCode(x2);
        hash = 31 * hash + Double.hashCode(y2);
        hash = 31 * hash + Double.hashCode(z2);
        hash = 31 * hash + Integer.hashCode(endColor);
        return 31 * hash + shine().hashCode();
    }

    @Override
    public String toString() {
        return "SegmentLight[" + x1 + " " + y1 + " " + z1 + " to " + x2 + " " + y2 + " " + z2 + ", "
            + shine().toString(endColor) + "]";
    }
}
