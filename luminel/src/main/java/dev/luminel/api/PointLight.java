package dev.luminel.api;

/**
 * A light at one point: a lamp, a lantern, a glowing block, built as
 * {@code PointLight.at(x, y, z).color(0xFFAA33).intensity(0.8F).reach(9)}, each step giving a new light. It starts
 * white, at full intensity, reaching {@link Light#DEFAULT_REACH} and facing every way; positions are as {@link Light}
 * says.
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

    /** A white light at that position, in blocks; a position not finite is refused. */
    public static PointLight at(double x, double y, double z) {
        return new PointLight(coordinate(x), coordinate(y), coordinate(z), Shine.DEFAULT);
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    /** The same light at another position, in blocks; a position not finite is refused. */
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
     * The same light facing the direction given, of any length: it lights only what is before it. A direction of no
     * length faces every way again; one not finite is refused.
     */
    public PointLight facing(double nx, double ny, double nz) {
        return new PointLight(x, y, z, shine().facing(nx, ny, nz));
    }

    /** Whether the light faces one way and lights only what is before it. */
    public boolean hasFacing() {
        return shine().faces();
    }

    /** The facing normal, of unit length, or zero when the light faces every way. */
    public double facingX() {
        return shine().facingX;
    }

    public double facingY() {
        return shine().facingY;
    }

    public double facingZ() {
        return shine().facingZ;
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
