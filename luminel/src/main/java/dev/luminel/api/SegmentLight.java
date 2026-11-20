package dev.luminel.api;

/**
 * A light along a straight stretch, its reach measured from the stretch's nearest point: a run of forty strip lights
 * is one segment light, not forty points. Built as
 * {@code SegmentLight.between(x1, y1, z1, x2, y2, z2).colour(0x33AAFF).reach(6)}, each step giving a new light, it
 * starts white, at full intensity, reaching {@link Light#DEFAULT_REACH} and facing every way; positions are as
 * {@link Light} says. Both ends may be the same point, which lights as a point light does. Its colour may run from
 * one end to the other ({@link #colours}).
 */
public final class SegmentLight extends Light {
    /** The colour at the second end, 0xRRGGBB; the first end's is the shine's. */
    private final int endColour;
    private final double x1;
    private final double y1;
    private final double z1;
    private final double x2;
    private final double y2;
    private final double z2;

    private SegmentLight(double x1, double y1, double z1, double x2, double y2, double z2, Shine shine,
        int endColour) {
        super(shine);
        this.endColour = endColour;
        this.x1 = x1;
        this.y1 = y1;
        this.z1 = z1;
        this.x2 = x2;
        this.y2 = y2;
        this.z2 = z2;
    }

    /** A white light along the stretch between the two ends, in blocks; an end not finite is refused. */
    public static SegmentLight between(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new SegmentLight(coordinate(x1), coordinate(y1), coordinate(z1), coordinate(x2), coordinate(y2),
            coordinate(z2), Shine.DEFAULT, Shine.DEFAULT.colour);
    }

    /** The first end. */
    public double x1() {
        return x1;
    }

    public double y1() {
        return y1;
    }

    public double z1() {
        return z1;
    }

    /** The second end. */
    public double x2() {
        return x2;
    }

    public double y2() {
        return y2;
    }

    public double z2() {
        return z2;
    }

    /** The same light between two other ends, in blocks; an end not finite is refused. */
    public SegmentLight movedTo(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new SegmentLight(coordinate(x1), coordinate(y1), coordinate(z1), coordinate(x2), coordinate(y2),
            coordinate(z2), shine(), endColour);
    }

    /** The colour at the first end, 0xRRGGBB, as {@link #startColour()}: the light's one colour unless it runs. */
    @Override
    public int colour() {
        return super.colour();
    }

    /** The colour at the first end, 0xRRGGBB. */
    public int startColour() {
        return super.colour();
    }

    /** The colour at the second end, 0xRRGGBB: the first end's unless the colour runs ({@link #colours}). */
    public int endColour() {
        return endColour;
    }

    /** The same light in another colour, 0xRRGGBB, at both ends; whatever is above those bits is dropped. */
    @Override
    public SegmentLight colour(int rgb) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().colour(rgb), Shine.rgb(rgb));
    }

    /**
     * The same light with its colour running from {@code startRgb} at the first end to {@code endRgb} at the second,
     * 0xRRGGBB each (whatever is above those bits is dropped): each place takes the colour of the stretch's point
     * nearest it, and standing in, takes its blocks' light over in that colour and as strongly. Each end eases on its
     * own in a smooth group, and the brighter ranks the light. Veil's light for a strip facing one way draws the
     * middle's colour throughout.
     */
    public SegmentLight colours(int startRgb, int endRgb) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().colour(startRgb), Shine.rgb(endRgb));
    }

    @Override
    public SegmentLight intensity(float intensity) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().intensity(intensity), endColour);
    }

    @Override
    public SegmentLight reach(float blocks) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().reach(blocks), endColour);
    }

    @Override
    public SegmentLight facing(double nx, double ny, double nz) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().facing(nx, ny, nz), endColour);
    }

    @Override
    public SegmentLight standingIn(boolean standsIn) {
        return new SegmentLight(x1, y1, z1, x2, y2, z2, shine().standingIn(standsIn), endColour);
    }

    @Override
    public SegmentLight standingInFor(int level) {
        return reach(reachOfLevel(level)).standingIn(true);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SegmentLight light && Double.compare(x1, light.x1) == 0
            && Double.compare(y1, light.y1) == 0 && Double.compare(z1, light.z1) == 0
            && Double.compare(x2, light.x2) == 0 && Double.compare(y2, light.y2) == 0
            && Double.compare(z2, light.z2) == 0 && endColour == light.endColour && shine().equals(light.shine());
    }

    @Override
    public int hashCode() {
        int hash = Double.hashCode(x1);
        hash = 31 * hash + Double.hashCode(y1);
        hash = 31 * hash + Double.hashCode(z1);
        hash = 31 * hash + Double.hashCode(x2);
        hash = 31 * hash + Double.hashCode(y2);
        hash = 31 * hash + Double.hashCode(z2);
        hash = 31 * hash + Integer.hashCode(endColour);
        return 31 * hash + shine().hashCode();
    }

    @Override
    public String toString() {
        return "SegmentLight[" + x1 + " " + y1 + " " + z1 + " to " + x2 + " " + y2 + " " + z2 + ", "
            + shine().toString(endColour) + "]";
    }
}
