package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The volume of a spot light with a beam in the air, by eight rays a cell within its cone and one everywhere else: so
 * it holds the walls every way, whichever way the light turns while the volume is still shown.
 */
class ConeVolumeTest {
    /** The height the lights hang at, in the middle of a section, and their reach. */
    private static final int Y = 72;
    private static final float REACH = 16;
    private static final double OUTER = 28;
    /** A wall across the way west of the light, and one half as high across the way east. */
    private static final int WEST_WALL = 2;
    private static final int EAST_WALL = 14;
    private static final double TOLERANCE = VisibilityVolumes.MOVE_TOLERANCE;

    /** Shown late for a lamp turned round, a volume without the walls behind it would light the room past them. */
    @Test
    void aVolumeShownLateForATurnedLampHoldsTheWallsItNowFaces() {
        VisibilityVolume volume = worked(spot(0, OUTER));
        TestSpot turned = spot(180, OUTER);
        assertFalse(volume.fits(turned, TOLERANCE));
        assertTrue(volume.servesLate(turned, null) && volume.sees(turned), "shown as its first");
        assertTrue(volume.servesLate(spot(60, OUTER), worked(spot(-60, OUTER))), "and for one turned less far off");
        assertEquals(255, share(volume, WEST_WALL + 1, Y, 8), "before the wall behind the light");
        assertEquals(0, share(volume, WEST_WALL - 2, Y, 8), "past it");
        int leastX = volume.leastX + volume.clearLeast[0];
        assertTrue(leastX > WEST_WALL, "no cell past the wall lies in the clear box, which starts at " + leastX);
    }

    @Test
    void aShadowsEdgeIsFineWithinTheConeAlone() {
        VisibilityVolume volume = worked(spot(0, OUTER));
        assertTrue(edges(volume, EAST_WALL + 8) > 0, "a cell half in the shadow of the wall ahead");
        VisibilityVolume once = worked(spot(0, OUTER, 0));
        assertEquals(0, edges(once, EAST_WALL + 8), "one ray sees all or nothing");
    }

    @Test
    void aVolumeServesTheConesHardlyWiderThanItsOwn() {
        VisibilityVolume volume = worked(spot(0, OUTER));
        assertTrue(volume.fits(spot(0, OUTER), TOLERANCE));
        assertTrue(volume.fits(spot(0, OUTER - 20), TOLERANCE), "narrower");
        assertTrue(volume.fits(spot(0, OUTER + 1), TOLERANCE), "a little wider, as while it opens");
        assertFalse(volume.fits(spot(0, OUTER + 5), TOLERANCE), "wider");
        assertFalse(volume.fits(spot(20, OUTER), TOLERANCE), "turned, as any light with a facing");
        assertTrue(volume.fits(spot(0, OUTER, 0), TOLERANCE), "finer than a light without a beam asks");
        VisibilityVolume once = worked(spot(0, OUTER, 0));
        assertFalse(once.fits(spot(0, OUTER), TOLERANCE), "not as fine as asked");
    }

    /** How many cells of the light's own row of a column of the volume see part of the light. */
    private static int edges(VisibilityVolume volume, int x) {
        int edges = 0;
        for (int y = Y - 6; y <= Y + 6; y++) {
            int share = share(volume, x, y, 8);
            edges += share > 0 && share < 255 ? 1 : 0;
        }
        return edges;
    }

    /** A block's share as the volume's texels hold it, 0 to 255. */
    private static int share(VisibilityVolume volume, int blockX, int blockY, int blockZ) {
        int slice = blockZ - volume.leastZ;
        int column = slice % volume.columns * volume.sizeX + blockX - volume.leastX;
        int row = slice / volume.columns * volume.sizeY + blockY - volume.leastY;
        return volume.texels.get((row * volume.width() + column) * 4) & 0xFF;
    }

    private static VisibilityVolume worked(TestSpot light) {
        OcclusionGrid grid = new OcclusionGrid(new BlockShapes());
        grid.follow(light.x1(), light.y1(), light.z1());
        grid.update((x, y, z, bits, tints, names) -> false, Long.MAX_VALUE / 2, System::nanoTime);
        for (int y = Y - 20; y <= Y + 20; y++) {
            for (int z = -12; z <= 28; z++) {
                grid.set(WEST_WALL, y, z, true);
                grid.set(EAST_WALL, y, z, y < Y);
            }
        }
        VisibilityVolume volume = new VisibilityVolume();
        assertTrue(volume.fit(light));
        volume.begin(grid, light.hasFacing());
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        return volume;
    }

    private static TestSpot spot(double turned, double outer) {
        return spot(turned, outer, 0.5F);
    }

    /** A spot light aimed east, turned so many degrees south, with its cone's outer half-angle in degrees. */
    private static TestSpot spot(double turned, double outer, float haze) {
        float edge = (float) Math.toRadians(outer);
        return new TestSpot(8.5, Y + 0.5, 8.5, Math.cos(Math.toRadians(turned)), 0, Math.sin(Math.toRadians(turned)),
            REACH, edge / 2, edge, haze);
    }
}
