package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * A block's faces' colours from its model's quads: a sprite's mean over the pixels that show, a face's colour that of
 * its quad, an overlay laid over it by what it covers, tinted quads multiplied by the tint, a face without quads
 * taking the others' mean, and each face's contrast above its colour.
 */
class FaceColoursTest {
    private static final int UP = 1;
    private static final int NORTH = 2;
    private static final float[] DIRT = {0.5F, 0.4F, 0.25F, 1F, 0F};
    private static final float[] WHITE_GRASS = {0.6F, 0.6F, 0.6F, 1F, 0F};
    private static final int GRASS_TINT = 0x80FF40;
    private static final int RGB = 0xFFFFFF;

    private final FaceColours colours = new FaceColours();
    private final int[] faces = new int[SurfacePalette.FACES];

    @Test
    void aSpritesMeanCountsOnlyThePixelsThatShow() {
        float[] mean = FaceColours.mean(new int[] {0xFFFF0000, 0xFF800000, 0x00FFFFFF, 0x0000FF00});
        assertArrayEquals(new float[] {0.75F, 0F, 0F, 0.5F, 0.33F}, mean, 0.01F,
            "half its pixels show, red and half red, a third of their mean apart");
        assertNull(FaceColours.mean(new int[] {0x00FFFFFF}), "a sprite showing nothing has no colour");
    }

    @Test
    void aBlockWithoutQuadsHasNoColours() {
        assertTrue(colours.none());
        colours.quad(UP, DIRT, false);
        assertFalse(colours.none());
        assertFalse(colours.tinted());
    }

    @Test
    void aFaceTakesItsQuadsColourAndAFaceWithoutQuadsTheOthersMean() {
        colours.quad(UP, new float[] {1F, 1F, 1F, 1F, 0F}, false);
        colours.quad(NORTH, new float[] {0F, 0F, 0F, 1F, 0F}, false);
        colours.colours(faces);
        assertEquals(0xFFFFFF, faces[UP] & RGB);
        assertEquals(0x000000, faces[NORTH] & RGB);
        assertEquals(0x808080, faces[0] & RGB, "a face no quad lies on");
    }

    @Test
    void aSpriteWithHolesGivesItsOwnColourWhole() {
        colours.quad(UP, new float[] {0.2F, 0.6F, 0.2F, 0.5F, 0F}, false);
        colours.colours(faces);
        assertEquals(0x339933, faces[UP] & RGB, "leaves are their leaves' colour, not darkened by the gaps between");
    }

    @Test
    void tintedQuadsAreMultipliedByTheTintWhereTheBlockStands() {
        colours.quad(UP, WHITE_GRASS, true);
        assertTrue(colours.tinted());
        colours.colours(GRASS_TINT, faces);
        assertEquals(0x4D9926, faces[UP] & RGB);
        colours.colours(faces);
        assertEquals(0x999999, faces[UP] & RGB, "untinted, the sprite as it is");
    }

    @Test
    void anOverlayLiesOverTheQuadBeforeItByWhatItCovers() {
        colours.quad(NORTH, DIRT, false);
        colours.quad(NORTH, new float[] {0.6F, 0.6F, 0.6F, 0.25F, 0F}, true);
        colours.colours(0x00FF00, faces);
        assertEquals(0x607330, faces[NORTH] & RGB, "three quarters dirt, a quarter the tinted overlay");
    }

    @Test
    void aFacesContrastRidesAboveItsColour() {
        colours.quad(UP, new float[] {0.5F, 0.5F, 0.5F, 1F, 0.25F}, false);
        colours.quad(NORTH, DIRT, false);
        colours.colours(faces);
        assertEquals(SurfacePalette.contrastByte(0.25F), faces[UP] >>> 24);
        assertEquals(1, faces[NORTH] >>> 24, "a plain face: no contrast, yet a colour known");
        assertEquals(SurfacePalette.contrastByte(0.125F), faces[0] >>> 24, "a face without quads, the others' mean");
    }
}
