package dev.luminel.api;

import dev.luminel.api.engine.MaskImage;
import java.util.Optional;
import java.util.function.IntBinaryOperator;

/**
 * An image a {@link SpotLight} shines through, like a slide in a projector. White lets the light through, black stops
 * it and a color tints it. Transparent parts stop it as black does. The image stands upright and is never mirrored as
 * seen from behind the lamp.
 *
 * <p>A mask only takes away from its own light. If Luminel can't draw the image, the light shines as the plain beam.
 * Give lights the same mask to share its image.
 *
 * <p>For example, {@code spot.mask(SpotMask.of("mymod:textures/mask/bat.png"))}.
 *
 * <p>Currently Luminel draws 16 different images at once and scales one longer than 256 pixels down to that.
 */
@CheckReturnValue
public final class SpotMask {
    private static final float MIN_ANGLE = 1F;
    private static final float MAX_ANGLE = 80F;
    /** The longest side of an image made at run time, so that none kept by mistake takes more than 64 MB. */
    private static final int MAX_SIDE = 4096;

    private final MaskImage image;
    /** The half-angle its longer side covers, in degrees, or null for the cone's outer angle. */
    private final Float angle;
    private final float outside;
    private final double upX;
    private final double upY;
    private final double upZ;

    private SpotMask(MaskImage image, Float angle, float outside, double upX, double upY, double upZ) {
        this.image = image;
        this.angle = angle;
        this.outside = outside;
        this.upX = upX;
        this.upY = upY;
        this.upZ = upZ;
    }

    private static SpotMask through(MaskImage image) {
        return new SpotMask(image, null, 0F, 0, 1, 0);
    }

    /**
     * Uses a PNG from the resource packs, such as {@code mymod:textures/mask/bat.png}, following the ID rules of
     * {@link LitQuads#textured}. A resource reload picks up a changed file. A missing or broken one is logged.
     *
     * @throws IllegalArgumentException for a null or invalid ID
     */
    public static SpotMask of(String texture) {
        return through(MaskImage.texture(LitQuads.checkedTexture(texture)));
    }

    /**
     * Draws an image at run time by asking for each pixel's {@code 0xAARRGGBB} color once, given its x and y, row by
     * row from the top left. For example, a ring is {@code SpotMask.draw(64, 64, (x, y) -> Math.abs(Math.hypot(x -
     * 31.5, y - 31.5) - 24) < 4 ? 0xFFFFFFFF : 0)}. Reuse the mask while its image stays the same.
     *
     * @throws IllegalArgumentException if a side isn't 1 to 4096 pixels
     */
    public static SpotMask draw(int width, int height, IntBinaryOperator argb) {
        if (Math.min(width, height) < 1 || Math.max(width, height) > MAX_SIDE) {
            throw new IllegalArgumentException("A mask's sides are 1 to " + MAX_SIDE + " pixels, not " + width + "x"
                + height);
        }
        int[] pixels = new int[width * height];
        for (int at = 0; at < pixels.length; at++) {
            pixels[at] = argb.applyAsInt(at % width, at / width);
        }
        return through(MaskImage.pixels(width, height, pixels));
    }

    /**
     * Sets the half-angle in degrees from the aim to the edge of the image's longer side, clamped to 1 through 80. Left
     * unset, the image spans the cone's outer angle, held to the same range. The cone still limits the light. Must be
     * finite.
     */
    public SpotMask angle(float degrees) {
        float held = Math.min(Math.max(Shine.finite(degrees, "mask angle"), MIN_ANGLE), MAX_ANGLE);
        return new SpotMask(image, held, outside, upX, upY, upZ);
    }

    /**
     * Sets the share of light that passes around the image, 0 by default, so the image stands alone in the dark. Use 1
     * for a dark shape in a bright circle. It also sets how far the lamp's color takes over its block's own light.
     * Clamped to 0 through 1. Must be finite.
     */
    public SpotMask outside(float share) {
        float held = Math.min(Math.max(Shine.finite(share, "share outside its mask"), 0F), 1F);
        return new SpotMask(image, angle, held, upX, upY, upZ);
    }

    /**
     * Points the image's top along a finite vector of any length, initially up (0, 1, 0). A group's pose turns it with
     * the aim. Only its part across the aim counts. When the two line up, the top points up instead. For a light aimed
     * straight down it then points north and for one aimed straight up south, as a player facing north sees the image.
     * A lamp that tilts through vertical flips the image there, unless a group's pose tilts it. A zero vector keeps the
     * current one.
     */
    public SpotMask up(double dx, double dy, double dz) {
        double[] way = Shine.unit(dx, dy, dz, "mask's up");
        return way == null ? this : new SpotMask(image, angle, outside, way[0], way[1], way[2]);
    }

    /** Returns the texture's ID, or empty for an image made at run time. */
    public Optional<String> texture() {
        return Optional.ofNullable(image.texture());
    }

    /** Returns the half-angle in degrees the image's longer side spans, or empty while it follows the cone. */
    public Optional<Float> angle() {
        return Optional.ofNullable(angle);
    }

    /** Returns the share of light passing beside the image, initially 0. */
    public float outside() {
        return outside;
    }

    /** Returns the X component of the unit vector the image's top points along. */
    public double upX() {
        return upX;
    }

    /** Returns the Y component of the unit vector the image's top points along. */
    public double upY() {
        return upY;
    }

    /** Returns the Z component of the unit vector the image's top points along. */
    public double upZ() {
        return upZ;
    }

    /** The image, for Luminel's side ({@link dev.luminel.api.engine.EngineSide#maskImage}). */
    MaskImage image() {
        return image;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SpotMask mask && Float.compare(outside, mask.outside) == 0
            && Double.compare(upX, mask.upX) == 0 && Double.compare(upY, mask.upY) == 0
            && Double.compare(upZ, mask.upZ) == 0 && angle().equals(mask.angle()) && image.equals(mask.image);
    }

    @Override
    public int hashCode() {
        int hash = image.hashCode();
        hash = 31 * hash + angle().hashCode();
        hash = 31 * hash + Float.hashCode(outside);
        hash = 31 * hash + Double.hashCode(upX);
        hash = 31 * hash + Double.hashCode(upY);
        return 31 * hash + Double.hashCode(upZ);
    }

    @Override
    public String toString() {
        boolean upright = upX == 0 && upY == 1 && upZ == 0;
        return "SpotMask[" + image + (angle == null ? "" : ", angle " + angle)
            + (outside == 0F ? "" : ", outside " + outside) + (upright ? "" : ", up " + upX + " " + upY + " " + upZ)
            + "]";
    }
}
