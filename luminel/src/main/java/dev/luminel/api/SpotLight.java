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
    /** Stays below 8, past which render.HazeBlock would tell the lens as another light's. */
    private static final float MAX_LENS = 2F;
    private static final float MAX_SPOT_REACH = 96F;
    private static final Shine AIMED_DOWN = Shine.DEFAULT.aim(0, -1, 0);

    private final double x;
    private final double y;
    private final double z;
    private final float innerAngle;
    private final float outerAngle;
    /** The image it shines through, or null for none. */
    private final SpotMask mask;
    private final float haze;
    private final float lens;

    private SpotLight(double x, double y, double z, Shine shine, float innerAngle, float outerAngle, SpotMask mask,
        float haze, float lens) {
        super(shine);
        this.x = x;
        this.y = y;
        this.z = z;
        this.innerAngle = innerAngle;
        this.outerAngle = outerAngle;
        this.mask = mask;
        this.haze = haze;
        this.lens = lens;
    }

    /** Creates a full-strength white beam aimed straight down at a finite position in blocks. */
    public static SpotLight at(double x, double y, double z) {
        return new SpotLight(coordinate(x), coordinate(y), coordinate(z), AIMED_DOWN, DEFAULT_INNER_ANGLE,
            DEFAULT_OUTER_ANGLE, null, 0F, 0F);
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
        return new SpotLight(coordinate(x), coordinate(y), coordinate(z), shine(), innerAngle, outerAngle, mask, haze,
            lens);
    }

    /** Aims along a finite vector of any length. A zero vector keeps the current aim. */
    public SpotLight aim(double dx, double dy, double dz) {
        return new SpotLight(x, y, z, shine().aim(dx, dy, dz), innerAngle, outerAngle, mask, haze, lens);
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
        return new SpotLight(x, y, z, shine(), Math.min(Math.max(innerDegrees, 0F), outer), outer, mask, haze, lens);
    }

    /**
     * Shines the beam through an image. Pass null to remove it. The cone keeps shaping the beam. The mask leaves the
     * {@link LightKey} unchanged.
     */
    public SpotLight mask(SpotMask mask) {
        return new SpotLight(x, y, z, shine(), innerAngle, outerAngle, mask, haze, lens);
    }

    /** Returns the image the beam shines through, or empty if none is set. */
    public Optional<SpotMask> mask() {
        return Optional.ofNullable(mask);
    }

    /**
     * Sets how thick the air looks in the beam, from 0 (clear) to 1 (dense fog). 0.1 is a hint of dust, 0.3 a beam
     * you can't miss in a dark room. It never hides more than half of what lies behind it. Initially 0. Clamped to 0
     * through 1. Must be finite. The haze leaves the {@link LightKey} unchanged.
     *
     * <p>The beam fades out as the light gets 40 to 48 blocks from the camera, even where the beam itself is nearer.
     * One that {@linkplain #reach reaches past 32} stays. Blocks stop it as they stop the light: without shadows,
     * set so or turned off by the player, it passes through walls. A light that asks for shadows and finds no room for
     * them shows no beam. All lights with shadows share that room: about 50 with a reach of 32 fit, more with a shorter
     * reach, fewer near slabs, stairs and other partial blocks.
     */
    public SpotLight haze(float thickness) {
        float held = Math.min(Math.max(Shine.finite(thickness, "haze"), 0F), 1F);
        return new SpotLight(x, y, z, shine(), innerAngle, outerAngle, mask, held, lens);
    }

    /** Returns how thick the air looks in the beam, initially 0. */
    public float haze() {
        return haze;
    }

    /**
     * Sets how wide the lamp's lens is, as a radius in blocks. The beam in the air starts that wide instead of in a
     * point. It changes nothing else, and with an outer angle of 90 degrees you see no difference. Initially 0. Clamped
     * to 0 through 2. Must be finite. The lens leaves the {@link LightKey} unchanged.
     */
    public SpotLight lens(float radius) {
        float held = Math.min(Math.max(Shine.finite(radius, "lens"), 0F), MAX_LENS);
        return new SpotLight(x, y, z, shine(), innerAngle, outerAngle, mask, haze, held);
    }

    /** Returns the radius of the lamp's lens in blocks, initially 0. */
    public float lens() {
        return lens;
    }

    @Override
    public SpotLight color(int rgb) {
        return new SpotLight(x, y, z, shine().color(rgb), innerAngle, outerAngle, mask, haze, lens);
    }

    @Override
    public SpotLight intensity(float intensity) {
        return new SpotLight(x, y, z, shine().intensity(intensity), innerAngle, outerAngle, mask, haze, lens);
    }

    /**
     * Sets the distance in blocks, clamped to 0 through 96. Before Luminel 1.7 the limit was 32. At zero the light
     * stays placed but cannot draw or stand in ({@link LightState#NOT_DRAWABLE}). Call this <em>after</em>
     * {@link #standsInFor(int)} to override the reach set by the block level. Must be finite. The beam dims with
     * distance. To light a large place, make it stronger with {@link #countsAs(float)}.
     *
     * <p>A wide beam reaches less far: all 96 blocks up to an outer angle of 32 degrees, 77 at 42 degrees, 64 at 55 and
     * 54 at 90. Past 32 blocks the light needs shadows, so that it can't shine through distant walls. It reaches 32 if
     * its group or the player has shadows off, or if a shader pack or Veil draws it. It is dark until its shadows are
     * ready, also each time you raise its reach past 32, and while Luminel has no room for them
     * ({@link LightState#WAITING_FOR_SHADOW}).
     */
    @Override
    public SpotLight reach(float blocks) {
        return new SpotLight(x, y, z, shine().reach(blocks, MAX_SPOT_REACH), innerAngle, outerAngle, mask, haze, lens);
    }

    /**
     * Sets the distance in blocks as {@link #reach} does.
     *
     * @deprecated Use {@link #reach}.
     */
    @Deprecated(since = "1.7.0")
    public SpotLight farReach(float blocks) {
        return reach(blocks);
    }

    /**
     * Sets how much the light dims on the way to its reach, from 0 (gentlest) to 1. Halfway to the reach, a falloff of
     * 1 leaves 11% of the light, 0.5 leaves 25% and 0 leaves 56%. At the light itself and at its reach nothing changes,
     * except that Veil makes the whole light brighter. If you raised {@link #countsAs(float)} to light the far end,
     * lower it again, or the light looks washed out. The beam in the air ({@link #haze}) stays as it is.
     *
     * <p>Initially 1. Clamped to 0 through 1. Must be finite. A lower falloff raises the light's ranking. Smoothing
     * applies as for intensity. Changing it preserves the {@link LightKey}.
     */
    public SpotLight falloff(float falloff) {
        return new SpotLight(x, y, z, shine().falloff(falloff), innerAngle, outerAngle, mask, haze, lens);
    }

    /** Returns how much the light dims on the way to its reach, initially 1. */
    public float falloff() {
        return shine().falloff;
    }

    @Override
    public SpotLight standsIn(boolean standsIn) {
        return new SpotLight(x, y, z, shine().standsIn(standsIn), innerAngle, outerAngle, mask, haze, lens);
    }

    @Override
    public SpotLight standsInFor(int level) {
        return reach(levelReach(level)).standsIn(true);
    }

    @Override
    public SpotLight standInShare(float share) {
        return new SpotLight(x, y, z, shine().share(share), innerAngle, outerAngle, mask, haze, lens);
    }

    @Override
    public SpotLight standInBox(BlockBox box) {
        return new SpotLight(x, y, z, shine().box(box), innerAngle, outerAngle, mask, haze, lens);
    }

    @Override
    public SpotLight countsAs(float lights) {
        return new SpotLight(x, y, z, shine().count(lights), innerAngle, outerAngle, mask, haze, lens);
    }

    @Override
    public SpotLight smooth(boolean on) {
        return new SpotLight(x, y, z, shine().smooth(on), innerAngle, outerAngle, mask, haze, lens);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SpotLight light && Double.compare(x, light.x) == 0
            && Double.compare(y, light.y) == 0 && Double.compare(z, light.z) == 0
            && Float.compare(innerAngle, light.innerAngle) == 0 && Float.compare(outerAngle, light.outerAngle) == 0
            && Objects.equals(mask, light.mask) && Float.compare(haze, light.haze) == 0
            && Float.compare(lens, light.lens) == 0 && shine().equals(light.shine());
    }

    @Override
    public int hashCode() {
        int hash = Double.hashCode(x);
        hash = 31 * hash + Double.hashCode(y);
        hash = 31 * hash + Double.hashCode(z);
        hash = 31 * hash + Float.hashCode(innerAngle);
        hash = 31 * hash + Float.hashCode(outerAngle);
        hash = 31 * hash + Objects.hashCode(mask);
        hash = 31 * hash + Float.hashCode(haze);
        hash = 31 * hash + Float.hashCode(lens);
        return 31 * hash + shine().hashCode();
    }

    @Override
    public String toString() {
        return "SpotLight[" + x + " " + y + " " + z + ", cone " + innerAngle + " to " + outerAngle + " degrees, "
            + shine() + (mask == null ? "" : ", mask " + mask) + (haze == 0F ? "" : ", haze " + haze)
            + (lens == 0F ? "" : ", lens " + lens) + "]";
    }
}
