package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The surface palette: an entry for each set of six faces' colours, nearly equal sets sharing one, each a column of
 * the texture with a face a row, uploaded only as it changes; the nearest entry once it is full, and all forgotten as
 * it is cleared.
 */
class SurfacePaletteTest {
    private static final int GREY = 0x34383C;
    private static final int GREEN = 0x5C9C34;

    private final SurfacePalette palette = new SurfacePalette();
    private final List<ByteBuffer> uploaded = new ArrayList<>();

    /** Six faces of one colour, plain. */
    private static int[] faces(int colour) {
        int[] faces = new int[SurfacePalette.FACES];
        Arrays.fill(faces, SurfacePalette.contrastByte(0F) << 24 | colour);
        return faces;
    }

    @Test
    void aSetOfColoursKeepsItsEntryAndNearlyEqualSetsShareIt() {
        int grey = palette.entry(faces(GREY));
        assertNotEquals(SurfacePalette.NONE, grey, "entry 0 is no colour");
        assertEquals(grey, palette.entry(faces(GREY)));
        assertEquals(grey, palette.entry(faces(GREY + 0x010101)), "a step of one in each channel is the same colour");
        assertNotEquals(grey, palette.entry(faces(GREEN)));
        int[] patterned = faces(GREY);
        patterned[3] = SurfacePalette.contrastByte(0.3F) << 24 | GREY;
        assertNotEquals(grey, palette.entry(patterned), "a face of the same colour but patterned is another set");
    }

    @Test
    void aContrastIsKeptToFifteenStepsAboveNone() {
        assertEquals(1, SurfacePalette.contrastByte(0F));
        assertEquals(1, SurfacePalette.contrastByte(0.01F));
        assertEquals(17, SurfacePalette.contrastByte(0.03F));
        assertEquals(241, SurfacePalette.contrastByte(0.5F));
        assertEquals(241, SurfacePalette.contrastByte(2F));
    }

    @Test
    void anEntryIsAColumnOfTheTextureWithARowAFace() {
        int[] log = faces(0x6C5430);
        log[0] = SurfacePalette.contrastByte(0.5F) << 24 | 0xB09058;
        log[1] = log[0];
        int entry = palette.entry(log);
        palette.upload((x, y, width, height, texels) -> uploaded.add(texels));
        ByteBuffer texels = uploaded.get(0);
        assertEquals(SurfacePalette.TEXTURE_WIDTH * SurfacePalette.TEXTURE_HEIGHT * 4, texels.remaining());
        int up = (SurfacePalette.TEXTURE_WIDTH + entry) * 4;
        assertEquals(0xB0, texels.get(up) & 0xFF, "red first");
        assertEquals(0x90, texels.get(up + 1) & 0xFF);
        assertEquals(0x58, texels.get(up + 2) & 0xFF);
        assertEquals(241, texels.get(up + 3) & 0xFF, "alpha is the face's contrast, here the most");
        assertEquals(0x6C5430, palette.colour(entry, 2));
        assertEquals(1, palette.alpha(entry, 2), "a plain face's alpha still marks a colour known");
        assertEquals(0, texels.getInt(0), "entry 0 holds nothing, alpha among it");
    }

    @Test
    void theTextureIsUploadedOnlyAsItChangesAndAgainWhenAsked() {
        palette.entry(faces(GREY));
        palette.upload((x, y, width, height, texels) -> uploaded.add(texels));
        palette.entry(faces(GREY));
        palette.upload((x, y, width, height, texels) -> uploaded.add(texels));
        assertEquals(1, uploaded.size(), "a set met before changes nothing");
        palette.entry(faces(GREEN));
        palette.upload((x, y, width, height, texels) -> uploaded.add(texels));
        assertEquals(2, uploaded.size());
        palette.uploadAgain();
        palette.upload((x, y, width, height, texels) -> uploaded.add(texels));
        assertEquals(3, uploaded.size(), "a texture made anew takes it all again");
    }

    @Test
    void aFullPaletteGivesTheNearestEntryUntilItIsCleared() {
        for (int n = 1; n < SurfacePalette.TEXTURE_WIDTH; n++) {
            assertEquals(n, palette.entry(faces((n & 0x3F) << 18 | n >> 6 << 10)));
        }
        assertFalse(palette.overflowed());
        int near = palette.entry(faces(7 << 18 | 0x08));
        assertEquals(7, near, "the nearest of the entries it holds");
        assertTrue(palette.overflowed());
        int generation = palette.generation();
        palette.clear();
        assertFalse(palette.overflowed());
        assertEquals(generation + 1, palette.generation(), "entries held from before are stale");
        assertEquals(1, palette.entry(faces(GREEN)), "a cleared palette starts again");
        assertEquals(GREEN, palette.colour(1, 0));
    }
}
