package dev.luminel.api.engine;

import java.util.Arrays;

/**
 * Internal key and content of a {@link dev.luminel.api.SpotMask}'s image. Either a texture in the resource packs by its
 * ID or pixels made at run time. Equal by ID or by content.
 */
public final class MaskImage {
    private static volatile boolean made;

    /** The texture's ID, or null for pixels made at run time. */
    private final String texture;
    private final int width;
    private final int height;
    /** The pixels, 0xAARRGGBB, rows from the top left; null for a texture. */
    private final int[] argb;
    private final int hash;

    private MaskImage(String texture, int width, int height, int[] argb) {
        this.texture = texture;
        this.width = width;
        this.height = height;
        this.argb = argb;
        hash = texture != null ? texture.hashCode() : 31 * width + Arrays.hashCode(argb);
        made = true;
    }

    /** Whether any mod has made a mask yet. */
    public static boolean anyMade() {
        return made;
    }

    /** Names a texture in the resource packs. */
    public static MaskImage texture(String id) {
        return new MaskImage(id, 0, 0, null);
    }

    /** Takes over an array of pixels that nobody changes from then on. */
    public static MaskImage pixels(int width, int height, int[] argb) {
        return new MaskImage(null, width, height, argb);
    }

    /** Returns the texture's ID, or null for pixels made at run time. */
    public String texture() {
        return texture;
    }

    /** Returns the width of the pixels, or zero for a texture. */
    public int width() {
        return width;
    }

    /** Returns the height of the pixels, or zero for a texture. */
    public int height() {
        return height;
    }

    /** Returns the pixels as {@code 0xAARRGGBB}, or null for a texture. The caller must leave the array unchanged. */
    public int[] argb() {
        return argb;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof MaskImage image) || hash != image.hash) {
            return false;
        }
        return texture != null ? texture.equals(image.texture)
            : image.texture == null && width == image.width && height == image.height
                && Arrays.equals(argb, image.argb);
    }

    @Override
    public int hashCode() {
        return hash;
    }

    @Override
    public String toString() {
        return texture != null ? texture : width + "x" + height + " pixels";
    }
}
