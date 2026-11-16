package dev.luminel.api;

/**
 * A light at one point: a lamp, a lantern, a glowing block. It is built fluently from where it is,
 * {@code PointLight.at(x, y, z).colour(0xFFAA33).intensity(0.8F).reach(9)}, each step giving a new light; until a
 * step says otherwise it is white, at full intensity, reaching {@link Light#DEFAULT_REACH} and facing every way.
 * Positions are world coordinates in blocks, as doubles, so a light far out (a ship's plot millions of blocks away)
 * stays where it is put; in a group that follows a pose they are the group's own coordinates instead.
 */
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
    public PointLight colour(int rgb) {
        return new PointLight(x, y, z, shine().colour(rgb));
    }

    @Override
    public PointLight intensity(float intensity) {
        return new PointLight(x, y, z, shine().intensity(intensity));
    }

    @Override
    public PointLight reach(float blocks) {
        return new PointLight(x, y, z, shine().reach(blocks));
    }

    @Override
    public PointLight facing(double nx, double ny, double nz) {
        return new PointLight(x, y, z, shine().facing(nx, ny, nz));
    }

    @Override
    public PointLight standingIn(boolean standsIn) {
        return new PointLight(x, y, z, shine().standingIn(standsIn));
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
