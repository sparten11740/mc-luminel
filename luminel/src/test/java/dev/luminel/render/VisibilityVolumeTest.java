package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A light's visibility volume: all of it in open air, none behind a wall, a pillar's shadow as wide as it hides, a
 * lamp's own block hiding nothing, a light near a solid face shining from beyond it, a strip on a wall lighting only
 * the room before it, and the same shares whether or not rays missing the box of solid blocks are marched; glass
 * tinting what lies beyond it, never the room a light lying on it faces, and never a place's reading beside a pane;
 * slabs, stairs, snow layers, doors and trapdoors stopping light only where a ray crosses their shapes, a light lying
 * on a slab shining up and not through it, one inside a shape shining from the open side nearest it, and a part-filled
 * cell seen from its open part and read by how much of its open box a place's block covers, never across a face
 * either open box falls short of, so a wall over snow reads as over the bare ground and none under a trapdoor or beside
 * a door's plate reads past it; the texels read as the shader reads them giving the same, the fast boxes' filtered
 * read among them, and the old blend of eight cells where no block is filled in part.
 */
class VisibilityVolumeTest {
    /** The height the tests' lights hang at, in the middle of a section. */
    private static final int Y = 72;
    /** A share as close as the tests ask: a byte's step. */
    private static final float CLOSE = 1 / 255F;
    /** Red and blue stained glass's tints, from their sprites' means as vanilla draws them. */
    private static final int RED_GLASS = GlassTints.tint(new float[] {0.6F, 0.2F, 0.2F, 0.46F, 0F});
    private static final int BLUE_GLASS = GlassTints.tint(new float[] {0.2F, 0.3F, 0.7F, 0.46F, 0F});
    /** A colour letting every channel through whole. */
    private static final int WHITE = 0xFFFFFF;

    /** The shapes the tests' grids name blocks' shapes by, and the names of those the tests place. */
    private final BlockShapes shapes = new BlockShapes();
    private final int bottomSlab = shapes.nameOf(new byte[] {0, 0, 0, 16, 8, 16});
    private final int topSlab = shapes.nameOf(new byte[] {0, 8, 0, 16, 16, 16});
    /** Stairs climbing east: a bottom half and the back's upper quarter. */
    private final int stairs = shapes.nameOf(new byte[] {0, 0, 0, 16, 8, 16, 8, 8, 0, 16, 16, 16});
    /** A door closed along its west side, and open along its north side. */
    private final int doorClosed = shapes.nameOf(new byte[] {0, 0, 0, 3, 16, 16});
    private final int doorOpen = shapes.nameOf(new byte[] {0, 0, 0, 16, 16, 3});
    /** Snow one layer deep and seven, and a closed bottom trapdoor. */
    private final int snow = shapes.nameOf(new byte[] {0, 0, 0, 16, 2, 16});
    private final int deepSnow = shapes.nameOf(new byte[] {0, 0, 0, 16, 14, 16});
    private final int trapdoor = shapes.nameOf(new byte[] {0, 0, 0, 16, 3, 16});
    /** Stairs turned round an outer corner: a bottom half and the north-east upper quarter. */
    private final int outerStairs = shapes.nameOf(new byte[] {0, 0, 0, 16, 8, 16, 8, 8, 0, 16, 16, 8});
    /** The shapes the random scenes scatter. */
    private final int[] kinds = {bottomSlab, topSlab, stairs, doorClosed, doorOpen, snow, deepSnow, trapdoor,
        outerStairs};

    private final Set<Long> solid = new HashSet<>();
    private final Map<Long, Integer> glass = new HashMap<>();
    private final Map<Long, Integer> shaped = new HashMap<>();

    @Test
    void openAirLetsAllOfTheLightThrough() {
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(17, volume.sizeX);
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                assertEquals(1F, volume.shareAt(x, Y - 3, z), CLOSE, "within the reach");
            }
        }
        assertEquals(0F, volume.shareAt(8, Y + 8, 8), CLOSE, "beyond the reach, where the shader never reads");
    }

    @Test
    void aWallKeepsTheLightOffWhatLiesBehindIt() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(2, Y, 0), CLOSE, "before the wall");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "behind the wall");
        assertEquals(0F, volume.shareAt(8, Y + 3, 3), CLOSE, "behind the wall, off to one side");
    }

    @Test
    void aPillarsShadowIsAsWideAsThePillarHides() {
        fill(2, Y - 8, 0, 2, Y + 8, 0);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(0F, volume.shareAt(8, Y, 0), CLOSE, "straight behind the pillar");
        assertEquals(0F, volume.shareAt(8, Y, -2), CLOSE, "within the shadow's edge, which widens behind it");
        assertEquals(0F, volume.shareAt(8, Y, 2), CLOSE, "the same the other way");
        assertEquals(1F, volume.shareAt(8, Y, 3), CLOSE, "past the shadow's edge");
        assertEquals(1F, volume.shareAt(5, Y, 5), CLOSE, "well off to its side");
    }

    @Test
    void aLampsOwnBlockHidesNothingRoundIt() {
        fill(0, Y, 0, 0, Y, 0);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 6));
        assertEquals(1F, volume.shareAt(1, Y, 0), CLOSE);
        assertEquals(1F, volume.shareAt(0, Y + 1, 0), CLOSE);
        assertEquals(1F, volume.shareAt(3, Y - 1, 2), CLOSE);
    }

    @Test
    void aLightNearASolidFaceShinesFromBeyondIt() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(point(3.1, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(2, Y, 0), CLOSE, "the room it faces");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "the room behind the wall");
    }

    @Test
    void aStripOnAWallLightsTheRoomBeforeItAndNotTheOneBehind() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(new TestLight(3, Y + 0.5, -3, 3, Y + 0.5, 3, 8, -1, 0, 0));
        assertEquals(1F, volume.shareAt(2, Y, 0), CLOSE, "the wall's own face");
        assertEquals(1F, volume.shareAt(-2, Y - 2, 4), CLOSE, "the room it faces");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "the room behind the wall");
    }

    @Test
    void theClearBoxFillsARoomAndStopsAtAShadow() {
        fill(-5, Y - 2, -5, 5, Y + 3, 5);
        clear(-4, Y - 1, -4, 4, Y + 2, 4);
        VisibilityVolume room = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(-4 - room.leastX, room.clearLeast[0], "out to the room's west wall");
        assertEquals(4 - room.leastX, room.clearMost[0]);
        assertEquals(Y - 1 - room.leastY, room.clearLeast[1], "down to its floor");
        assertEquals(Y + 2 - room.leastY, room.clearMost[1], "up to its ceiling");
        solid.clear();
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume walled = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(2 - walled.leastX, walled.clearMost[0], "up to the wall, whose far side is dark");
        assertEquals(0, walled.clearLeast[0], "the open side out to the box's edge, past the reach");
    }

    @Test
    void raysMissingTheBoxOfSolidBlocksAreClearAsTheMarchFindsThem() {
        Random random = new Random(20261115L);
        List<DrawnLight> lights = List.of(point(0.5, Y + 0.5, 0.5, 8), point(-3.2, Y + 1.9, 2.7, 6),
            new TestLight(-3, Y + 0.5, -3, 3, Y + 2.5, 3, 7, 0, 0, 0),
            new TestLight(3, Y + 0.5, -3, 3, Y + 0.5, 3, 8, -1, 0, 0));
        for (int scene = 0; scene < 12; scene++) {
            solid.clear();
            if (scene % 2 == 0) {
                scatter(random, 4 + scene * 4, -10, Y - 10, -10, 10, Y - 1, 10);
            } else {
                scatter(random, 4 + scene * 4, 5, Y - 5, 5, 10, Y + 5, 10);
            }
            for (DrawnLight light : lights) {
                assertSameShares(light, "scene " + scene);
            }
        }
    }

    @Test
    void theMaskIsClearOnlyWhereEveryPlaceReadsAllOfTheLight() {
        scatter(new Random(7), 40, -6, Y - 4, -6, 6, Y + 4, 6);
        clear(0, Y, 0, 0, Y, 0);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        ShadowMask mask = new ShadowMask();
        mask.follow(0, Y, 0);
        volume.markShadowed(mask, 3, new byte[2][volume.cells()]);
        int clear = 0;
        int shadowed = 0;
        for (int cell = 0; cell < volume.cells(); cell++) {
            int x = volume.leastX + cell % volume.sizeX;
            int y = volume.leastY + cell / volume.sizeX % volume.sizeY;
            int z = volume.leastZ + cell / (volume.sizeX * volume.sizeY);
            if ((mask.at(x, y, z) >> 3 & 1) != 0) {
                shadowed++;
                continue;
            }
            clear++;
            assertEquals(0, mask.at(x, y, z), "no other light's bit");
            assertAllSeenWithin(volume, x, y, z);
        }
        assertTrue(clear > 1000 && shadowed > 100, clear + " blocks clear, " + shadowed + " that may be shadowed");
        assertEquals(-1, mask.at(40, Y, 0), "a block outside the window may be shadowed by every light");
    }

    @Test
    void glassTintsTheLightBeyondItAndNotBeforeIt() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertTrue(volume.coloured);
        assertEquals(1F, volume.shareAt(2, Y, 0), CLOSE, "before the glass");
        assertEquals(WHITE, volume.tintSeenAt(2, Y, 0), "before the glass");
        assertEquals(1F, volume.shareAt(5, Y, 0), CLOSE, "glass stops nothing");
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(5, Y, 0), "beyond the glass");
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(7, Y + 3, -4), "beyond it, slanting through it once");
    }

    @Test
    void glassTwoBlocksThickTintsOnceAsTheGameDrawsNoFaceBetween() {
        glaze(3, Y - 8, -8, 4, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(6, Y, 0));
    }

    @Test
    void glassBehindGlassTintsTwice() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        glaze(4, Y - 8, -8, 4, Y + 8, 8, BLUE_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        int seen = volume.tintSeenAt(6, Y, 0);
        for (int shift = 0; shift <= 16; shift += 8) {
            float through = (RED_GLASS >> shift & 255) * (BLUE_GLASS >> shift & 255) / 255F;
            assertEquals(through, seen >> shift & 255, 1F, "the channel shifted by " + shift);
        }
    }

    @Test
    void aBoxWithoutGlassIsNotColoured() {
        glaze(30, Y, 0, 30, Y, 0, RED_GLASS);
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(false, volume.coloured, "glass beyond the box");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "behind the wall");
    }

    @Test
    void aStripLyingOnGlassLightsTheRoomItFacesUntinted() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(new TestLight(3, Y + 0.5, -3, 3, Y + 0.5, 3, 12, -1, 0, 0));
        assertAllUntinted(volume, 2, Integer.MAX_VALUE, "the room the strip faces");
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(6, Y, 0), "the room behind the glass");
    }

    @Test
    void aCornerStripByGlassAndAWallLightsTheRoomUntinted() {
        glaze(3, Y - 8, -12, 3, Y + 8, 12, RED_GLASS);
        fill(-12, Y - 8, 3, 3, Y + 8, 3);
        DrawnLight corner = new TestLight(2.75, Y - 1.5, 2.75, 2.75, Y + 2.5, 2.75, 12, -Math.sqrt(0.5), 0,
            -Math.sqrt(0.5));
        assertAllUntinted(worked(corner), 2, 2, "the room the strip faces, grazing the glass along its face");
    }

    @Test
    void aLightNearAGlassFaceShinesFromBeyondItAndOneDeepInGlassFromItsBlock() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume near = worked(point(3.1, Y + 0.5, 0.5, 8));
        assertEquals(WHITE, near.tintSeenAt(1, Y, 0), "the room it lies before");
        assertEquals(RED_GLASS & WHITE, near.tintSeenAt(6, Y, 0), "through the glass");
        VisibilityVolume deep = worked(point(3.5, Y + 0.5, 0.5, 8));
        assertEquals(WHITE, deep.tintSeenAt(1, Y, 0), "its own glass tints none of its light");
        assertEquals(WHITE, deep.tintSeenAt(6, Y, 0), "either way");
    }

    @Test
    void aLightNearAGlassFaceReachesSlantedCellsBeforeItUntinted() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(3.1, Y + 0.5, 0.5, 8));
        assertEquals(WHITE, volume.tintSeenAt(2, Y + 3, -4), "slanted up and along the glass, before it");
        assertEquals(WHITE, volume.tintSeenAt(-4, Y - 3, 6), "slanted down and along it, farther");
    }

    @Test
    void aSegmentInGlassEndingOnABlocksFaceReachesSlantedCellsBeforeItUntinted() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(new TestLight(3.1, Y + 0.5, -2, 3.1, Y + 0.5, 2, 8, 0, 0, 0));
        assertEquals(WHITE, volume.tintSeenAt(2, Y + 4, 6), "beyond its end, slanted up and along the glass");
        assertEquals(WHITE, volume.tintSeenAt(2, Y - 3, -6), "beyond its start, slanted down and along it");
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(5, Y, 0), "through the glass");
    }

    @Test
    void aLampNearTwoFacesShinesThroughTheNearestOpenOne() {
        fill(3, Y, 0, 3, Y, 0);
        fill(2, Y, 0, 2, Y, 0);
        VisibilityVolume volume = worked(point(3.1, Y + 0.5, 0.2, 8));
        assertEquals(1F, volume.shareAt(3, Y, -3), CLOSE, "past the open face, a tenth of a block farther");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "past the lamp's far side, which it no longer shines from");
    }

    @Test
    void aFacingLightLiftedIntoGlassBesideAFloorShinesFromBeforeTheGlass() {
        fill(-8, Y - 1, -8, 10, Y - 1, 8);
        glaze(3, Y, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(new TestLight(2.7, Y + 0.05, -2, 2.7, Y + 0.05, 2, 8, 1, 0, 0));
        assertEquals(WHITE, volume.tintSeenAt(0, Y + 1, 0), "the room it lies in");
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(6, Y + 1, 0), "through the glass it faces");
    }

    @Test
    void aLightNearASolidFaceLightsSlantedCellsBeforeIt() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(point(3.1, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(2, Y + 3, -4), CLOSE, "slanted up and along the wall, before it");
        assertEquals(1F, volume.shareAt(-4, Y - 3, 6), CLOSE, "slanted down and along it, farther");
    }

    @Test
    void theClearBoxStopsShortOfGlass() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(2 - volume.leastX, volume.clearMost[0], "up to the glass");
    }

    @Test
    void theMaskMarksGlassAndWhatLiesTintedBeyondIt() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        ShadowMask mask = new ShadowMask();
        mask.follow(0, Y, 0);
        volume.markShadowed(mask, 0, new byte[2][volume.cells()]);
        assertEquals(1, mask.at(3, Y, 0) & 1, "the glass");
        assertEquals(1, mask.at(6, Y, 0) & 1, "tinted beyond it");
        assertEquals(0, mask.at(2, Y, 0) & 1, "before the glass, which no place reads past");
        assertEquals(0, mask.at(-3, Y, 0) & 1, "the open room before it");
    }

    @Test
    void aColouredTexelHoldsEachChannelAndGlassLetsNoneIn() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(RED_GLASS & WHITE, Integer.reverseBytes(texel(volume, 5, Y, 0)) >>> 8,
            "red, green and blue beyond the glass");
        assertEquals(255, texel(volume, 5, Y, 0) >>> 24, "letting light in");
        assertEquals(0, texel(volume, 3, Y, 0), "the glass itself");
        assertEquals(0xFFFFFFFF, texel(volume, 2, Y, 0), "before the glass");
    }

    @Test
    void raysMissingTheBoxOfGlassAndSolidBlocksAreUntintedAsTheMarchFindsThem() {
        Random random = new Random(20261117L);
        List<DrawnLight> lights = List.of(point(0.5, Y + 0.5, 0.5, 8),
            new TestLight(-3, Y + 0.5, -3, 3, Y + 2.5, 3, 7, 0, 0, 0));
        for (int scene = 0; scene < 8; scene++) {
            solid.clear();
            glass.clear();
            scatter(random, 4 + scene * 4, -10, Y - 10, -10, 10, Y - 1, 10);
            scatterGlass(random, 6 + scene * 4, 4, Y - 5, -10, 10, Y + 5, 10);
            for (DrawnLight light : lights) {
                assertSameShares(light, "scene " + scene);
            }
        }
    }

    @Test
    void aGlassBlockChangedInTheBoxMakesTheVolumeStale() {
        glaze(3, Y, 0, 3, Y, 0, RED_GLASS);
        DrawnLight light = point(0.5, Y + 0.5, 0.5, 8);
        OcclusionGrid grid = grid(light.x1(), light.y1(), light.z1());
        VisibilityVolume volume = new VisibilityVolume();
        assertTrue(volume.fit(light));
        volume.begin(grid, false);
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        assertEquals(false, volume.stale(grid), "nothing changed");
        grid.setTint(3, Y, 0, BLUE_GLASS);
        assertTrue(volume.stale(grid), "the red glass made blue");
        volume.begin(grid, false);
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        grid.setTint(3, Y, 0, GlassTints.NONE);
        assertTrue(volume.stale(grid), "the glass taken away");
    }

    @Test
    void aSlabFloorKeepsALightUnderItFromTheRoomAbove() {
        shape(-8, Y + 2, -8, 8, Y + 2, 8, bottomSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(3, Y + 1, 2), CLOSE, "the room under the floor");
        assertEquals(0F, volume.shareAt(3, Y + 2, 2), CLOSE, "the slab's open half, over it");
        assertEquals(0F, volume.shareAt(3, Y + 3, 2), CLOSE, "the room over it");
        assertEquals(0F, volume.shareAt(0, Y + 4, 0), CLOSE, "straight over the light");
        assertEquals(0xF0 | 0xF8 << 8 | 0xF0 << 16, volume.openBoxAt(3, Y + 2, 2), "the slab's open box, its top half");
    }

    @Test
    void aTopSlabCeilingAndStairsKeepALightUnderThemFromTheRoomAbove() {
        shape(-8, Y + 2, -8, 8, Y + 2, 8, topSlab);
        assertEquals(0F, worked(point(0.5, Y + 0.5, 0.5, 8)).shareAt(3, Y + 3, 2), CLOSE, "over top slabs");
        shape(-8, Y + 2, -8, 8, Y + 2, 8, stairs);
        assertEquals(0F, worked(point(0.5, Y + 0.5, 0.5, 8)).shareAt(3, Y + 3, 2), CLOSE, "over stairs");
    }

    @Test
    void aLightLyingOnASlabShinesUpAndNotThroughIt() {
        shape(-8, Y, -8, 8, Y, 8, bottomSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.55, 0.5, 8));
        assertEquals(1F, volume.shareAt(3, Y + 1, 2), CLOSE, "the room it lies in");
        assertEquals(1F, volume.shareAt(3, Y, 2), CLOSE, "the open half of a slab beside it");
        assertEquals(0F, volume.shareAt(3, Y - 1, 2), CLOSE, "the room under the floor");
    }

    @Test
    void aLightInsideAShapeShinesFromTheOpenSideNearestIt() {
        shape(-8, Y + 2, -8, 8, Y + 2, 8, bottomSlab);
        VisibilityVolume under = worked(point(0.5, Y + 2 + 1 / 32.0, 0.5, 8));
        assertEquals(1F, under.shareAt(3, Y + 1, 2), CLOSE, "a 32nd into its underside: the room under the floor");
        assertEquals(0F, under.shareAt(3, Y + 3, 2), CLOSE, "and not the room over it");
        VisibilityVolume over = worked(point(0.5, Y + 2.45, 0.5, 8));
        assertEquals(1F, over.shareAt(3, Y + 3, 2), CLOSE, "a 20th under its top: the room over it");
        assertEquals(0F, over.shareAt(3, Y + 1, 2), CLOSE, "and not the room under it");
    }

    @Test
    void aLightOverATrapdoorsPlateShinesOverIt() {
        shape(-8, Y, -8, 8, Y, 8, trapdoor);
        VisibilityVolume volume = worked(point(0.5, Y + 0.22, 0.5, 8));
        assertEquals(1F, volume.shareAt(3, Y + 1, 2), CLOSE, "the room over the trapdoors");
        assertEquals(0F, volume.shareAt(3, Y - 1, 2), CLOSE, "the room under them");
    }

    @Test
    void slabsBesideALightLetItOverThem() {
        shape(1, Y, -3, 6, Y, 3, bottomSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.75, 0.5, 8));
        for (int x = 2; x <= 6; x++) {
            assertEquals(1F, volume.shareAt(x, Y + 1, 0), CLOSE, "over the slab at " + x);
        }
    }

    @Test
    void aSlabStopsARaySlantingThroughItsSolidHalf() {
        shape(2, Y, 0, 2, Y, 0, bottomSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.25, 0.5, 8));
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "past the slab, level with its solid half");
        assertEquals(1F, volume.shareAt(4, Y + 1, 0), CLOSE, "over it");
    }

    @Test
    void aClosedDoorStopsLightAndAnOpenOneLetsItBy() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        clear(3, Y, 0, 3, Y + 1, 0);
        shape(3, Y, 0, 3, Y + 1, 0, doorClosed);
        assertEquals(0F, worked(point(0.5, Y + 0.5, 0.5, 8)).shareAt(5, Y, 0), CLOSE, "beyond the closed door");
        shape(3, Y, 0, 3, Y + 1, 0, doorOpen);
        assertEquals(1F, worked(point(0.5, Y + 0.5, 0.5, 8)).shareAt(5, Y, 0), CLOSE, "beyond the open door");
    }

    @Test
    void aWallOverSnowOrTrapdoorsReadsTheLightDownToThem() {
        fill(-8, Y - 1, -8, 8, Y - 1, 8);
        fill(3, Y, -8, 3, Y + 4, 8);
        for (int floor : new int[] {snow, deepSnow, trapdoor, bottomSlab}) {
            shape(-8, Y, -8, 2, Y, 8, floor);
            VisibilityVolume volume = worked(point(0.5, Y + 2.5, 0.5, 8));
            double top = shapes.boxes(floor)[4] / 16.0;
            for (double over = 0.05; over < 0.6; over += 0.1) {
                assertEquals(1F, read(volume, 2.5, Y + top + over, 0.5), CLOSE, "the wall " + over + " over the top");
            }
        }
    }

    @Test
    void aThinFloorKeepsALightUnderItFromTheRoomAbove() {
        shape(-8, Y + 2, -8, 8, Y + 2, 8, trapdoor);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(0F, volume.shareAt(3, Y + 2, 2), CLOSE, "its own cell, over it");
        assertEquals(0F, volume.shareAt(3, Y + 3, 2), CLOSE, "the room over it");
        assertEquals(0F, read(volume, 2.5, Y + 2.5, 0.5), CLOSE, "a wall half a block over it");
    }

    @Test
    void aPlaceUnderASlabReadsNoneOfItsOpenHalf() {
        shape(-8, Y, -8, 8, Y, 8, bottomSlab);
        VisibilityVolume under = worked(point(0.5, Y - 1.5, 0.5, 8));
        assertEquals(1F, read(under, 2.5, Y - 0.05, 0.5), CLOSE,
            "a wall's top just under the floor, lit from under it");
        VisibilityVolume over = worked(point(0.5, Y + 2.5, 0.5, 8));
        assertEquals(1F, read(over, 2.5, Y + 1, 0.5), CLOSE, "the slab's top, half a block off it");
        assertEquals(0F, read(over, 2.5, Y - 0.05, 0.5), CLOSE, "just under the floor, none from over it");
        VisibilityVolume lying = worked(point(0.5, Y + 0.55, 0.5, 8));
        assertEquals(0F, read(lying, 2.5, Y - 0.1, 0.5), CLOSE, "nor from a light lying on it");
    }

    @Test
    void aThinFloorKeepsALightOverItFromTheRoomUnder() {
        shape(-8, Y, -8, 8, Y, 8, trapdoor);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        for (double under = 0.05; under < 0.5; under += 0.1) {
            assertEquals(0, shaderRead(volume, new double[] {2.5, Y - under, 0.5}, true)[0], CLOSE,
                "a wall " + under + " under the trapdoors");
        }
    }

    @Test
    void aDoorsPlateKeepsALightPastItFromThePlacesWithinItsBlock() {
        fill(3, Y - 1, -8, 3, Y + 4, 8);
        clear(3, Y, 0, 3, Y + 1, 0);
        shape(3, Y, 0, 3, Y + 1, 0, doorClosed);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        for (double past = 0.2; past < 0.85; past += 0.1) {
            assertEquals(0, shaderRead(volume, new double[] {3 + past, Y + 0.5, 0.5}, true)[0], CLOSE,
                "within the door's block " + past + " in");
        }
    }

    @Test
    void anOuterCornerOfStairsHoldsTheLargestBoxOfItsOpenPart() {
        assertEquals(0x70 | 0xF8 << 8 | 0xF0 << 16, shapes.openBox(outerStairs), "the open half west, up");
        assertEquals(0xF0 | 0x70 << 8 | 0xF0 << 16, shapes.openBox(topSlab), "a top slab's open half under it");
    }

    @Test
    void aPartialVolumesSecondLayerNamesEachCellsOpenBoxAndFastBox() {
        shape(3, Y, 0, 3, Y, 0, stairs);
        fill(-3, Y, 0, -3, Y, 0);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertTrue(volume.partial());
        assertEquals(0x70 | 0xF8 << 8 | 0xF0 << 16, shapes.openBox(stairs), "the stairs' open quarter, west and up");
        assertEquals(shapes.openBox(stairs), paletteBox(volume, texel(volume, 3, Y, 0, 1) & 0xFF), "the stairs");
        assertEquals(BlockShapes.WHOLE_BOX, paletteBox(volume, texel(volume, 1, Y, 0, 1) & 0xFF), "open air");
        assertEquals(BlockShapes.NO_BOX, paletteBox(volume, texel(volume, -3, Y, 0, 1) & 0xFF), "a solid block");
        assertEquals(255 | 255 << 8, texel(volume, 3, Y, 0, 0) & 0xFFFF, "in the first layer, the stairs as open air");
        assertEquals(0x70 | 0xF8 << 8 | 0xF0 << 16, texel(volume, 2, Y, -1, 1) >>> 8,
            "places round the stairs read as open air only west of their block and over their lower half");
        assertEquals(BlockShapes.WHOLE_BOX, texel(volume, 0, Y + 2, 0, 1) >>> 8, "every place far from them does");
    }

    @Test
    void theTexelsReadAsTheShaderReadsThemGiveTheBlendOfOpenBoxes() {
        Random random = new Random(20261119L);
        for (int scene = 0; scene < 8; scene++) {
            scatterShapes(random, scene % 2 == 1);
            VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
            assertEquals(scene % 2 == 1, volume.coloured, "scene " + scene + " coloured");
            int fast = 0;
            for (int place = 0; place < 4000; place++) {
                double[] p = {-5 + random.nextDouble() * 11, Y - 5 + random.nextDouble() * 11,
                    -5 + random.nextDouble() * 11};
                double[] weighed = weighedRead(volume, p);
                String where = "scene " + scene + " at " + Arrays.toString(p);
                assertArrayEquals(weighed, shaderRead(volume, p, false), 1e-4, where + ", eight read apart");
                assertArrayEquals(weighed, shaderRead(volume, p, true), 1e-4, where + ", the fast box allowed");
                fast += inFastBox(volume, p) ? 1 : 0;
            }
            assertTrue(fast > 1000, fast + " places in fast boxes");
        }
    }

    @Test
    void whereNoBlockIsFilledInPartTheShaderReadsTheOldBlendOfEightCells() {
        Random random = new Random(20261120L);
        for (int scene = 0; scene < 6; scene++) {
            solid.clear();
            glass.clear();
            shaped.clear();
            scatter(random, 40, -8, Y - 6, -8, 8, Y + 6, 8);
            if (scene % 2 == 1) {
                scatterGlass(random, 20, -8, Y - 6, -8, 8, Y + 6, 8);
            }
            shape(-8, Y - 8, -8, -8, Y - 8, -8, bottomSlab);
            VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
            assertTrue(volume.partial());
            for (int place = 0; place < 3000; place++) {
                double[] p = {-5 + random.nextDouble() * 11, Y - 5 + random.nextDouble() * 11,
                    -5 + random.nextDouble() * 11};
                assertArrayEquals(oldBlend(volume, p), shaderRead(volume, p, false), 1e-4,
                    "scene " + scene + " at " + Arrays.toString(p));
            }
        }
    }

    @Test
    void raysMissingTheBoxOfSlabsAndSolidBlocksAreClearAsTheMarchFindsThem() {
        Random random = new Random(20261118L);
        int[] kinds = {bottomSlab, topSlab, stairs, doorClosed, snow, trapdoor};
        List<DrawnLight> lights = List.of(point(0.5, Y + 0.5, 0.5, 8),
            new TestLight(-3, Y + 0.5, -3, 3, Y + 2.5, 3, 7, 0, 0, 0));
        for (int scene = 0; scene < 8; scene++) {
            solid.clear();
            shaped.clear();
            scatter(random, 4 + scene * 4, -10, Y - 10, -10, 10, Y - 1, 10);
            for (int i = 0; i < 6 + scene * 4; i++) {
                int x = 4 + random.nextInt(7);
                int y = Y - 5 + random.nextInt(11);
                int z = -10 + random.nextInt(21);
                shape(x, y, z, x, y, z, kinds[i % kinds.length]);
            }
            for (DrawnLight light : lights) {
                assertSameShares(light, "scene " + scene);
            }
        }
    }

    @Test
    void aSlabChangedInTheBoxMakesTheVolumeStale() {
        shape(3, Y, 0, 3, Y, 0, bottomSlab);
        DrawnLight light = point(0.5, Y + 0.5, 0.5, 8);
        OcclusionGrid grid = grid(light.x1(), light.y1(), light.z1());
        VisibilityVolume volume = new VisibilityVolume();
        assertTrue(volume.fit(light));
        volume.begin(grid, false);
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        assertEquals(false, volume.stale(grid), "nothing changed");
        grid.setShape(3, Y, 0, topSlab);
        assertTrue(volume.stale(grid), "the slab turned over");
        volume.begin(grid, false);
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        grid.setShape(3, Y, 0, BlockShapes.NONE);
        assertTrue(volume.stale(grid), "the slab taken away");
    }

    /** Finds every block of the volume within a box west and north of {@code mostX}, {@code mostZ} untinted. */
    private static void assertAllUntinted(VisibilityVolume volume, int mostX, int mostZ, String where) {
        for (int cell = 0; cell < volume.cells(); cell++) {
            int x = volume.leastX + cell % volume.sizeX;
            int y = volume.leastY + cell / volume.sizeX % volume.sizeY;
            int z = volume.leastZ + cell / (volume.sizeX * volume.sizeY);
            if (x <= mostX && z <= mostZ && !volume.solidAt(x, y, z)) {
                assertEquals(WHITE, volume.tintSeenAt(x, y, z), where + ", the block at " + x + ", " + y + ", " + z);
            }
        }
    }

    /** A block's texel in a coloured volume's texture, a cell a texel, as the shader reads it: red the lowest byte. */
    private static int texel(VisibilityVolume volume, int x, int y, int z) {
        return texel(volume, x, y, z, 0);
    }

    /** A block's texel in a layer of a volume's rectangle, as the shader reads it unfiltered. */
    private static int texel(VisibilityVolume volume, int x, int y, int z, int layer) {
        return cellTexel(volume, new int[] {x - volume.leastX, y - volume.leastY, z - volume.leastZ}, layer);
    }

    /** A cell's texel in a layer of a volume's rectangle, the cell held within the volume, as the shader reads it. */
    private static int cellTexel(VisibilityVolume volume, int[] cell, int layer) {
        int x = Math.min(cell[0], volume.sizeX - 1);
        int y = Math.min(cell[1], volume.sizeY - 1);
        int z = Math.min(cell[2], volume.sizeZ - 1);
        return texelAt(volume, z % volume.columns * volume.sizeX + x,
            z / volume.columns * volume.sizeY + y + layer * volume.rows * volume.sizeY);
    }

    /** The texel at a column and row of a volume's rectangle. */
    private static int texelAt(VisibilityVolume volume, int column, int row) {
        return volume.texels.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            .getInt((row * volume.width() + column) * VisibilityVolume.TEXEL_BYTES);
    }

    /** An entry of a partial volume's palette of open boxes, from the rows after its second layer. */
    private static int paletteBox(VisibilityVolume volume, int entry) {
        return texelAt(volume, entry % volume.width(), 2 * volume.rows * volume.sizeY + entry / volume.width());
    }

    /** A place within reach in cells from the box's least corner, held within its first and last cells' middles. */
    private static double[] cellsOf(VisibilityVolume volume, double[] place) {
        return new double[] {held(place[0] - volume.leastX, volume.sizeX), held(place[1] - volume.leastY, volume.sizeY),
            held(place[2] - volume.leastZ, volume.sizeZ)};
    }

    /** The least of the eight cells round a place in cells, and the place's own cell. */
    private static int[] leastOf(double[] at) {
        return new int[] {(int) Math.floor(at[0] - 0.5), (int) Math.floor(at[1] - 0.5), (int) Math.floor(at[2] - 0.5)};
    }

    private static int[] ownOf(double[] at) {
        return new int[] {(int) Math.floor(at[0]), (int) Math.floor(at[1]), (int) Math.floor(at[2])};
    }

    /** Whether a place lies in the fast box of the least of its eight cells, as the shader asks it. */
    private static boolean inFastBox(VisibilityVolume volume, double[] place) {
        double[] at = cellsOf(volume, place);
        int[] least = leastOf(at);
        int box = cellTexel(volume, least, 1) >>> 8;
        for (int axis = 0; axis < 3; axis++) {
            double past = at[axis] - least[axis] - 0.5;
            if (past < low(box, axis) / 16.0 || past > high(box, axis) / 16.0) {
                return false;
            }
        }
        return true;
    }

    /** A packed box's least and most sixteenth along an axis. */
    private static int low(int box, int axis) {
        return box >> 8 * axis & 15;
    }

    private static int high(int box, int axis) {
        return (box >> 8 * axis + 4 & 15) + 1;
    }

    /**
     * What the shader reads at a place from the volume's texels, red, green and blue: within the fast box of the least
     * of its eight cells, if {@code fast}, the first layer's filtered read; elsewhere the eight cells read apart, each
     * by its open box from the palette and the face rule.
     */
    private static double[] shaderRead(VisibilityVolume volume, double[] place, boolean fast) {
        double[] at = cellsOf(volume, place);
        if (fast && inFastBox(volume, place)) {
            return filteredRead(volume, at);
        }
        int[] least = leastOf(at);
        int[] own = ownOf(at);
        int ownBox = paletteBox(volume, cellTexel(volume, own, 1) & 0xFF);
        double[] seen = new double[3];
        double open = 0;
        for (int corner = 0; corner < 8; corner++) {
            int[] near = {least[0] + (corner & 1), least[1] + (corner >> 1 & 1), least[2] + (corner >> 2)};
            int box = paletteBox(volume, cellTexel(volume, near, 1) & 0xFF);
            double weight = cutOff(near, own, box, ownBox) ? 0 : covered(at, near, box);
            int shares = cellTexel(volume, near, 0);
            for (int channel = 0; channel < 3; channel++) {
                seen[channel] += weight * (shares >> (volume.coloured ? 8 * channel : 0) & 0xFF) / 255.0;
            }
            open += weight;
        }
        return normalised(seen, open);
    }

    /**
     * The first layer's filtered read at a place in cells, as the shader's luminelVolumeShare or luminelVolumeColour:
     * across x and y within a slice by the filter's weights, then between that slice's and the next.
     */
    private static double[] filteredRead(VisibilityVolume volume, double[] at) {
        double[] inside = {at[0] - 0.5, at[1] - 0.5, at[2] - 0.5};
        int slice = (int) inside[2];
        double up = inside[2] - slice;
        double[] below = sliceRead(volume, inside, slice);
        double[] above = volume.coloured ? sliceRead(volume, inside, Math.min(slice + 1, volume.sizeZ - 1)) : below;
        double[] seen = new double[3];
        if (volume.coloured) {
            Arrays.setAll(seen, channel -> below[channel] * (1 - up) + above[channel] * up);
            return normalised(seen, below[3] * (1 - up) + above[3] * up);
        }
        Arrays.fill(seen, below[0] * (1 - up) + below[2] * up);
        return normalised(seen, below[1] * (1 - up) + below[3] * up);
    }

    /** A slice's four bytes at a place, between the four texels round it by the filter's weights. */
    private static double[] sliceRead(VisibilityVolume volume, double[] inside, int slice) {
        int x = (int) Math.floor(inside[0]);
        int y = (int) Math.floor(inside[1]);
        double[] read = new double[4];
        for (int corner = 0; corner < 4; corner++) {
            double weight = (corner % 2 == 0 ? 1 - (inside[0] - x) : inside[0] - x)
                * (corner / 2 == 0 ? 1 - (inside[1] - y) : inside[1] - y);
            int texel = weight > 0 ? cellTexel(volume, new int[] {x + corner % 2, y + corner / 2, slice}, 0) : 0;
            Arrays.setAll(read, b -> read[b] + weight * (texel >> 8 * b & 0xFF) / 255.0);
        }
        return read;
    }

    /** Each channel of what the cells round a place let through over how open they are, none among closed cells. */
    private static double[] normalised(double[] seen, double open) {
        double[] share = new double[3];
        Arrays.setAll(share, channel -> open > 1.0 / 64 ? seen[channel] / open : 0);
        return share;
    }

    /**
     * Whether a cell counts for nothing at a place by the face rule: along an axis it lies off the place's own cell,
     * its open box or the own cell's falls short of the face between them, unless the own cell lets no light in.
     */
    private static boolean cutOff(int[] near, int[] own, int box, int ownBox) {
        boolean ownClosed = high(ownBox, 0) <= low(ownBox, 0);
        for (int axis = 0; axis < 3; axis++) {
            if (near[axis] == own[axis]) {
                continue;
            }
            boolean below = near[axis] < own[axis];
            boolean reaches = below ? high(box, axis) == 16 : low(box, axis) == 0;
            boolean ownReaches = ownClosed || (below ? low(ownBox, axis) == 0 : high(ownBox, axis) == 16);
            if (!reaches || !ownReaches) {
                return true;
            }
        }
        return false;
    }

    /**
     * What the cells as the volume worked them out give at a place, red, green and blue: each of the eight weighed by
     * how much of its open box the block-wide footprint round the place covers, none by the face rule.
     */
    private static double[] weighedRead(VisibilityVolume volume, double[] place) {
        double[] at = cellsOf(volume, place);
        int[] least = leastOf(at);
        int[] own = ownOf(at);
        int ownBox = boxOf(volume, own);
        double[] seen = new double[3];
        double open = 0;
        for (int corner = 0; corner < 8; corner++) {
            int[] near = {least[0] + (corner & 1), least[1] + (corner >> 1 & 1), least[2] + (corner >> 2)};
            int box = boxOf(volume, near);
            double weight = cutOff(near, own, box, ownBox) ? 0 : covered(at, near, box);
            double[] channels = channelsOf(volume, near);
            Arrays.setAll(seen, channel -> seen[channel] + weight * channels[channel]);
            open += weight;
        }
        return normalised(seen, open);
    }

    /**
     * The old blend of the eight cells round a place, red, green and blue: by the filter's weights alone, a cell
     * counting whole unless it lets no light in.
     */
    private static double[] oldBlend(VisibilityVolume volume, double[] place) {
        double[] at = cellsOf(volume, place);
        int[] least = leastOf(at);
        double[] seen = new double[3];
        double open = 0;
        for (int corner = 0; corner < 8; corner++) {
            int[] near = {least[0] + (corner & 1), least[1] + (corner >> 1 & 1), least[2] + (corner >> 2)};
            double weight = boxOf(volume, near) == BlockShapes.NO_BOX ? 0 : tent(at, near);
            double[] channels = channelsOf(volume, near);
            Arrays.setAll(seen, channel -> seen[channel] + weight * channels[channel]);
            open += weight;
        }
        return normalised(seen, open);
    }

    /** The filter's weight of a cell at a place, both in cells. */
    private static double tent(double[] at, int[] cell) {
        double weight = 1;
        for (int axis = 0; axis < 3; axis++) {
            weight *= Math.max(0, 1 - Math.abs(at[axis] - cell[axis] - 0.5));
        }
        return weight;
    }

    /** A cell's open box as the volume holds it, the cell held within the volume. */
    private static int boxOf(VisibilityVolume volume, int[] cell) {
        return volume.openBoxAt(volume.leastX + Math.min(cell[0], volume.sizeX - 1),
            volume.leastY + Math.min(cell[1], volume.sizeY - 1), volume.leastZ + Math.min(cell[2], volume.sizeZ - 1));
    }

    /** What a cell lets through of each channel, its share times the tint seen there, a byte each as texels hold. */
    private static double[] channelsOf(VisibilityVolume volume, int[] cell) {
        int x = volume.leastX + Math.min(cell[0], volume.sizeX - 1);
        int y = volume.leastY + Math.min(cell[1], volume.sizeY - 1);
        int z = volume.leastZ + Math.min(cell[2], volume.sizeZ - 1);
        int share = Math.round(volume.shareAt(x, y, z) * 255);
        int tint = volume.tintSeenAt(x, y, z);
        double[] channels = new double[3];
        Arrays.setAll(channels, c -> volume.coloured ? (share * (tint >> 16 - 8 * c & 0xFF) + 127) / 255 / 255.0
            : share / 255.0);
        return channels;
    }

    /** Scatters solid blocks and blocks of every shape, glass too if asked, round a light at the box's middle. */
    private void scatterShapes(Random random, boolean withGlass) {
        solid.clear();
        glass.clear();
        shaped.clear();
        scatter(random, 30, -8, Y - 6, -8, 8, Y + 6, 8);
        if (withGlass) {
            scatterGlass(random, 20, -8, Y - 6, -8, 8, Y + 6, 8);
        }
        for (int i = 0; i < 80; i++) {
            int x = -8 + random.nextInt(17);
            int y = Y - 6 + random.nextInt(13);
            int z = -8 + random.nextInt(17);
            glass.remove(key(x, y, z));
            shape(x, y, z, x, y, z, kinds[i % kinds.length]);
        }
        clear(0, Y, 0, 0, Y, 0);
        glass.remove(key(0, Y, 0));
        shaped.remove(key(0, Y, 0));
    }

    /**
     * Finds every place tried in a block reading all of the light, as the shader reads the eight cells round it, of
     * the places it reads at all: those within the light's reach of 8 and the half block a lit surface is read off.
     */
    private static void assertAllSeenWithin(VisibilityVolume volume, int x, int y, int z) {
        for (int corner = 0; corner < 27; corner++) {
            double px = x + 0.01 + corner % 3 * 0.49;
            double py = y + 0.01 + corner / 3 % 3 * 0.49;
            double pz = z + 0.01 + corner / 9 * 0.49;
            if (Math.sqrt(Math.pow(px - 0.5, 2) + Math.pow(py - Y - 0.5, 2) + Math.pow(pz - 0.5, 2)) <= 8.5) {
                assertEquals(1F, read(volume, px, py, pz), 1e-6F, "the place " + px + ", " + py + ", " + pz);
            }
        }
    }

    /**
     * The share the shader reads at a place within reach of a volume holding no glass: between the eight cells round
     * it, each weighed by how much of its open box the block-wide footprint round the place covers, none by the face
     * rule (the whole block for open air, none for a cell that stops light), the place held within the box's cells'
     * middles, and none among cells that all stop light.
     */
    private static float read(VisibilityVolume volume, double px, double py, double pz) {
        return (float) weighedRead(volume, new double[] {px, py, pz})[0];
    }

    /** A place along an axis, in cells from the box's least corner, held between its first and last cells' middles. */
    private static double held(double at, int size) {
        return Math.min(Math.max(at, 0.5), size - 0.5);
    }

    /** How much of an open box, packed a byte an axis, at a cell, the block-wide footprint round a place covers. */
    private static double covered(double[] at, int[] cell, int box) {
        double covered = 1;
        for (int axis = 0; axis < 3; axis++) {
            int bytes = box >> 8 * axis & 0xFF;
            double low = cell[axis] + (bytes & 15) / 16.0;
            double high = cell[axis] + ((bytes >> 4) + 1) / 16.0;
            covered *= Math.max(0, Math.min(at[axis] + 0.5, high) - Math.max(at[axis] - 0.5, low));
        }
        return covered;
    }

    /** Sets that many random blocks solid in a box clear of the lights, given by its least and most block. */
    private void scatter(Random random, int count, int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int i = 0; i < count; i++) {
            int x = x1 + random.nextInt(x2 - x1 + 1);
            int y = y1 + random.nextInt(y2 - y1 + 1);
            int z = z1 + random.nextInt(z2 - z1 + 1);
            fill(x, y, z, x, y, z);
        }
    }

    /** Sets that many random blocks to red glass in a box clear of the lights, given by its least and most block. */
    private void scatterGlass(Random random, int count, int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int i = 0; i < count; i++) {
            int x = x1 + random.nextInt(x2 - x1 + 1);
            int y = y1 + random.nextInt(y2 - y1 + 1);
            int z = z1 + random.nextInt(z2 - z1 + 1);
            glaze(x, y, z, x, y, z, i % 2 == 0 ? RED_GLASS : BLUE_GLASS);
        }
    }

    /** Works a light's volume out with the box test and without it, and finds the same shares and clear box. */
    private void assertSameShares(DrawnLight light, String scene) {
        VisibilityVolume tested = worked(light);
        VisibilityVolume marched = new VisibilityVolume();
        marched.boxTest = false;
        assertTrue(marched.fit(light));
        marched.begin(grid(light.x1(), light.y1(), light.z1()), light.hasFacing());
        assertTrue(marched.advance(Long.MAX_VALUE, System::nanoTime));
        for (int z = 0; z < tested.sizeZ; z++) {
            for (int y = 0; y < tested.sizeY; y++) {
                assertSameRow(tested, marched, y, z, scene);
            }
        }
        assertEquals(Arrays.toString(marched.clearLeast), Arrays.toString(tested.clearLeast), scene);
        assertEquals(Arrays.toString(marched.clearMost), Arrays.toString(tested.clearMost), scene);
    }

    private static void assertSameRow(VisibilityVolume tested, VisibilityVolume marched, int y, int z, String scene) {
        for (int x = 0; x < tested.sizeX; x++) {
            int atX = tested.leastX + x;
            int atY = tested.leastY + y;
            int atZ = tested.leastZ + z;
            assertEquals(marched.shareAt(atX, atY, atZ), tested.shareAt(atX, atY, atZ),
                scene + ", the cell at " + atX + ", " + atY + ", " + atZ);
            assertEquals(marched.tintSeenAt(atX, atY, atZ), tested.tintSeenAt(atX, atY, atZ),
                scene + ", the tint at " + atX + ", " + atY + ", " + atZ);
        }
    }

    private OcclusionGrid grid(double x, double y, double z) {
        OcclusionGrid grid = new OcclusionGrid(shapes);
        grid.follow(x, y, z);
        grid.update(this::read, Long.MAX_VALUE / 2, System::nanoTime);
        return grid;
    }

    private VisibilityVolume worked(DrawnLight light) {
        VisibilityVolume volume = new VisibilityVolume();
        assertTrue(volume.fit(light));
        volume.begin(grid(light.x1(), light.y1(), light.z1()), light.hasFacing());
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        return volume;
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    solid.add(key(x, y, z));
                }
            }
        }
    }

    /** Fills the blocks between two corners with glass of a tint. */
    private void glaze(int x1, int y1, int z1, int x2, int y2, int z2, int tint) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    glass.put(key(x, y, z), tint);
                }
            }
        }
    }

    /** Gives the blocks between two corners that shape, by its name ({@link BlockShapes}). */
    private void shape(int x1, int y1, int z1, int x2, int y2, int z2, int name) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    shaped.put(key(x, y, z), name);
                }
            }
        }
    }

    private void clear(int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    solid.remove(key(x, y, z));
                }
            }
        }
    }

    private boolean read(int sectionX, int sectionY, int sectionZ, long[] bits, int[] tints, byte[] names) {
        boolean tinted = false;
        for (int block = 0; block < SectionSlots.SECTION_VOLUME; block++) {
            int x = sectionX * 16 + (block & 15);
            int z = sectionZ * 16 + (block >> 4 & 15);
            int y = sectionY * 16 + (block >> 8);
            if (solid.contains(key(x, y, z))) {
                bits[block >> 6] |= 1L << block;
            } else if (glass.containsKey(key(x, y, z))) {
                tints[block] = glass.get(key(x, y, z));
                tinted = true;
            } else if (shaped.containsKey(key(x, y, z))) {
                names[block] = shaped.get(key(x, y, z)).byteValue();
            }
        }
        return tinted;
    }

    private static long key(int x, int y, int z) {
        return ((long) x & 0xFFFFF) | ((long) y & 0xFFFFF) << 20 | ((long) z & 0xFFFFF) << 40;
    }

    private static DrawnLight point(double x, double y, double z, float reach) {
        return new TestLight(x, y, z, x, y, z, reach, 0, 0, 0);
    }

    /** A light as a backend is handed it, with shadows. */
    private record TestLight(double x1, double y1, double z1, double x2, double y2, double z2, float reach,
        double facingX, double facingY, double facingZ) implements DrawnLight {
        @Override
        public int colour() {
            return 0xFFFFFF;
        }

        @Override
        public float intensity() {
            return 1F;
        }

        @Override
        public boolean hasFacing() {
            return facingX != 0 || facingY != 0 || facingZ != 0;
        }

        @Override
        public float fade() {
            return 1F;
        }

        @Override
        public boolean shadows() {
            return true;
        }
    }
}
