package dev.luminel.api;

import java.util.Objects;
import java.util.Optional;

/**
 * A beam aimed from one point. Angles run from the center to the edge, so a 30-degree outer angle makes a beam 60
 * degrees across. A pose rotates the aim. Blocks cast shadows as they would for a point at the source.
 *
 * <p>For example, {@code SpotLight.at(x, y, z).aim(0, -1, 0).cone(20, 30).color(0xFFF4E0).reach(24)}.
 */
@CheckReturnValue
public final class SpotLight extends Light {
    /** Initial half-angle in degrees where the edge starts to soften. */
    public static final float DEFAULT_INNER_ANGLE = atRunTime(20F);
    /** Initial half-angle in degrees where the beam ends. */
    public static final float DEFAULT_OUTER_ANGLE = atRunTime(30F);
    /** Largest half-angle in degrees, covering the whole forward hemisphere. */
    public static final float MAX_ANGLE = atRunTime(90F);
    private static final Shine AIMED_DOWN = Shine.DEFAULT.aim(0, -1, 0);

    private final double x;
    private final double y;
    private final double z;
    private final float innerAngle;
    private final float outerAngle;
    /** The image it shines through, or null for none. */
    private final SpotMask mask;

    private SpotLight(double x, double y, double z, Shine shine, float innerAngle, float outerAngle, SpotMask mask) {
        super(shine);
        this.x = x;
        this.y = y;
        this.z = z;
        this.innerAngle = innerAngle;
        this.outerAngle = outerAngle;
        this.mask = mask;
    }

    /** Creates a full-strength white beam aimed straight down at a finite position in blocks. */
    public static SpotLight at(double x, double y, double z) {
        return new SpotLight(coordinate(x), coordinate(y), coordinate(z), AIMED_DOWN, DEFAULT_INNER_ANGLE,
            DEFAULT_OUTER_ANGLE, null);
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

    /** Returns the half-angle in degrees inside which only distance dims the beam. */
    public float innerAngle() {
        return innerAngle;
    }

    /** Returns the half-angle in degrees beyond which the beam gives no light. */
    public float outerAngle() {
        return outerAngle;
    }

    /** Returns a copy at a new position in blocks. Coordinates must be finite. */
    public SpotLight movedTo(double x, double y, double z) {
        return new SpotLight(coordinate(x), coordinate(y), coordinate(z), shine(), innerAngle, outerAngle, mask);
    }

    /** Aims along a finite vector of any length. A zero vector keeps the current aim. */
    public SpotLight aim(double dx, double dy, double dz) {
        return new SpotLight(x, y, z, shine().aim(dx, dy, dz), innerAngle, outerAngle, mask);
    }

    /** Returns the X component of the unit aim vector. */
    public double aimX() {
        return shine().facingX;
    }

    /** Returns the Y component of the unit aim vector. */
    public double aimY() {
        return shine().facingY;
    }

    /** Returns the Z component of the unit aim vector. */
    public double aimZ() {
        return shine().facingZ;
    }

    /**
     * Sets half-angles in degrees from the aim. The beam fades from full strength at the inner angle to zero at the
     * outer angle. Equal angles give a hard edge. Luminel clamps the outer angle to 0 through {@link #MAX_ANGLE} and
     * the inner angle to 0 through the resulting outer angle. Both must be finite.
     */
    public SpotLight cone(float innerDegrees, float outerDegrees) {
        if (!Float.isFinite(innerDegrees) || !Float.isFinite(outerDegrees)) {
            throw new IllegalArgumentException("A spot light's cone is two finite angles, not " + innerDegrees
                + " and " + outerDegrees);
        }
        float outer = Math.min(Math.max(outerDegrees, 0F), MAX_ANGLE);
        return new SpotLight(x, y, z, shine(), Math.min(Math.max(innerDegrees, 0F), outer), outer, mask);
    }

    /**
     * Shines the beam through an image. Pass null to remove it. The cone keeps shaping the beam. The mask leaves the
     * {@link LightKey} unchanged.
     */
    public SpotLight mask(SpotMask mask) {
        return new SpotLight(x, y, z, shine(), innerAngle, outerAngle, mask);
    }

    /** Returns the image the beam shines through, or empty if none is set. */
    public Optional<SpotMask> mask() {
        return Optional.ofNullable(mask);
    }

    @Override
    public SpotLight color(int rgb) {
        return new SpotLight(x, y, z, shine().color(rgb), innerAngle, outerAngle, mask);
    }

    @Override
    public SpotLight intensity(float intensity) {
        return new SpotLight(x, y, z, shine().intensity(intensity), innerAngle, outerAngle, mask);
    }

    @Override
    public SpotLight reach(float blocks) {
        return new SpotLight(x, y, z, shine().reach(blocks), innerAngle, outerAngle, mask);
    }

    @Override
    public SpotLight standsIn(boolean standsIn) {
        return new SpotLight(x, y, z, shine().standsIn(standsIn), innerAngle, outerAngle, mask);
    }

    @Override
    public SpotLight standsInFor(int level) {
        return reach(levelReach(level)).standsIn(true);
    }

    @Override
    public SpotLight standInShare(float share) {
        return new SpotLight(x, y, z, shine().share(share), innerAngle, outerAngle, mask);
    }

    @Override
    public SpotLight standInBox(BlockBox box) {
        return new SpotLight(x, y, z, shine().box(box), innerAngle, outerAngle, mask);
    }

    @Override
    public SpotLight countsAs(float lights) {
        return new SpotLight(x, y, z, shine().count(lights), innerAngle, outerAngle, mask);
    }

    @Override
    public SpotLight smooth(boolean on) {
        return new SpotLight(x, y, z, shine().smooth(on), innerAngle, outerAngle, mask);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SpotLight light && Double.compare(x, light.x) == 0
            && Double.compare(y, light.y) == 0 && Double.compare(z, light.z) == 0
            && Float.compare(innerAngle, light.innerAngle) == 0 && Float.compare(outerAngle, light.outerAngle) == 0
            && Objects.equals(mask, light.mask) && shine().equals(light.shine());
    }

    @Override
    public int hashCode() {
        int hash = Double.hashCode(x);
        hash = 31 * hash + Double.hashCode(y);
        hash = 31 * hash + Double.hashCode(z);
        hash = 31 * hash + Float.hashCode(innerAngle);
        hash = 31 * hash + Float.hashCode(outerAngle);
        hash = 31 * hash + Objects.hashCode(mask);
        return 31 * hash + shine().hashCode();
    }

    @Override
    public String toString() {
        return "SpotLight[" + x + " " + y + " " + z + ", cone " + innerAngle + " to " + outerAngle + " degrees, "
            + shine() + (mask == null ? "" : ", mask " + mask) + "]";
    }
}
