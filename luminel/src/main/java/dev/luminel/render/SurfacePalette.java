package dev.luminel.render;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The colours the surface grid's bytes name ({@link LevelSurfaces}): up to 255 sets of six, a colour a face of a block,
 * each set a column of an RGBA8 texture and each face a row, in the order of the game's directions (down, up, north,
 * south, west, east). A texel's alpha is how much the face's texture varies round its colour, 1 to 241 for a contrast
 * of 0 to {@link #MOST_CONTRAST}, by which the shader knows how far the picture's detail is the block's own. Entry 0
 * is no colour, its alpha 0, which the shader takes for a surface it must read off the picture. Colours are kept to
 * six bits a channel and contrasts to four, so nearly equal faces share an entry.
 */
public final class SurfacePalette {
    /** The texture's size in texels: an entry a column, a face a row. */
    public static final int TEXTURE_WIDTH = 256;
    public static final int TEXTURE_HEIGHT = 6;
    /** The faces of a block, and of an entry. */
    public static final int FACES = TEXTURE_HEIGHT;
    /** The entry of a block without a colour. */
    public static final int NONE = 0;
    private static final int TEXEL_BYTES = 4;
    /** The contrast a texel's full alpha stands for: the deviation of a texture's pixels over their mean. */
    public static final float MOST_CONTRAST = 0.5F;
    /** A channel's bits kept, and half the step between two kept values, added before the rest are dropped. */
    private static final int KEPT = 0xFC;
    private static final int HALF_STEP = 2;
    private static final int CHANNEL = 0xFF;
    private static final int RGB = 0xFFFFFF;
    /** The steps a contrast is kept to, and the alpha between two of them. */
    private static final int CONTRAST_STEPS = 15;
    private static final int CONTRAST_STEP = (CHANNEL - 1) / CONTRAST_STEPS;

    /** The texture's texels, a row a face: red, green, blue and alpha a byte each. */
    private final ByteBuffer texels = ByteBuffer.allocateDirect(TEXTURE_WIDTH * TEXTURE_HEIGHT * TEXEL_BYTES);
    private final Map<List<Integer>, Integer> entries = new HashMap<>();
    /** The entries taken, entry 0 among them. */
    private int count = 1;
    /** Whether the texels have changed since last uploaded. */
    private boolean changed = true;
    /** Whether a set of colours has had to take the nearest entry, the palette being full. */
    private boolean overflowed;
    /** How often the palette has been cleared, by which those holding its entries know them stale. */
    private int generation;

    /** A contrast as a texel's alpha: 1 for none, 241 for {@link #MOST_CONTRAST} and beyond, in 15 steps. */
    public static int contrastByte(float contrast) {
        float share = Math.max(0F, Math.min(1F, contrast / MOST_CONTRAST));
        return 1 + Math.round(share * CONTRAST_STEPS) * CONTRAST_STEP;
    }

    /**
     * The entry of a set of six faces, each its colour under its contrast's byte, 0xCCRRGGBB: its own, made if the
     * palette has room, or else the entry nearest it.
     */
    public int entry(int[] faces) {
        Integer[] kept = new Integer[FACES];
        for (int face = 0; face < FACES; face++) {
            kept[face] = kept(faces[face]);
        }
        List<Integer> key = Arrays.asList(kept);
        Integer known = entries.get(key);
        if (known != null) {
            return known;
        }
        if (count == TEXTURE_WIDTH) {
            overflowed = true;
            return nearest(key);
        }
        int entry = count++;
        entries.put(key, entry);
        for (int face = 0; face < FACES; face++) {
            texels.putInt(texel(entry, face), kept[face] << 8 | kept[face] >>> 24);
        }
        changed = true;
        return entry;
    }

    /** A face's colour of an entry as the texture holds it, 0xRRGGBB. */
    public int colour(int entry, int face) {
        return texels.getInt(texel(entry, face)) >>> 8;
    }

    /** A face's alpha of an entry as the texture holds it: its contrast's byte. */
    public int alpha(int entry, int face) {
        return texels.getInt(texel(entry, face)) & CHANNEL;
    }

    /** Whether a set of colours has had to take another's entry since the palette was last cleared. */
    public boolean overflowed() {
        return overflowed;
    }

    /** How often the palette has been cleared: entries from before a clearing name other colours now. */
    public int generation() {
        return generation;
    }

    /** Forgets every entry, as the game's textures are loaded again or the palette has filled with colours gone. */
    public void clear() {
        entries.clear();
        for (int at = 0; at < texels.capacity(); at += Integer.BYTES) {
            texels.putInt(at, 0);
        }
        count = 1;
        changed = true;
        overflowed = false;
        generation++;
    }

    /** Has the texture uploaded again, as into one made anew. */
    public void uploadAgain() {
        changed = true;
    }

    /** Hands over the whole texture if its texels have changed since last uploaded. */
    public void upload(GameLightGrid.Upload upload) {
        if (changed) {
            changed = false;
            upload.rectangle(0, 0, TEXTURE_WIDTH, TEXTURE_HEIGHT, texels.duplicate());
        }
    }

    private static int texel(int entry, int face) {
        return (face * TEXTURE_WIDTH + entry) * TEXEL_BYTES;
    }

    /** A face with each channel of its colour rounded to the bits kept, its contrast's byte as it is. */
    private static int kept(int colour) {
        int result = colour & CHANNEL << 24;
        for (int shift = 0; shift <= 16; shift += 8) {
            result |= (Math.min((colour >> shift & CHANNEL) + HALF_STEP, CHANNEL) & KEPT) << shift;
        }
        return result;
    }

    /** The entry whose colours lie nearest a set's, by the squares of their channels' differences. */
    private int nearest(List<Integer> key) {
        int best = 1;
        long least = Long.MAX_VALUE;
        for (int entry = 1; entry < count; entry++) {
            long distance = distance(entry, key);
            if (distance < least) {
                least = distance;
                best = entry;
            }
        }
        return best;
    }

    private long distance(int entry, List<Integer> key) {
        long sum = 0;
        for (int face = 0; face < FACES; face++) {
            int own = colour(entry, face);
            int other = key.get(face) & RGB;
            for (int shift = 0; shift <= 16; shift += 8) {
                int difference = (own >> shift & CHANNEL) - (other >> shift & CHANNEL);
                sum += difference * difference;
            }
        }
        return sum;
    }
}
