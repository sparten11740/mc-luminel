package dev.luminel.compat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

/**
 * Sable's ships as Luminel reads them: only with Sable installed beside a companion from 1.6 up to 2, whose names it
 * calls; a ship placed as Sable's renderer places it, by its position, orientation and rotation point, its scale left
 * out; a ship's world box turned back into its plot as a box of whole blocks that grows as the ship turns; and the
 * distance from the camera to a ship's box. Until a frame in a level has read them, no ship is found.
 */
class SableTest {
    /** How close two coordinates must be to count as the same, in blocks. */
    private static final double CLOSE = 1e-9;
    /** A ship's rotation point in its plot, as far out as Sable's plots lie. */
    private static final Vector3d ROTATION_POINT = new Vector3d(20_480_008.5, 100.5, 20_480_012.5);
    /** Where that ship is in the world. */
    private static final Vector3d POSITION = new Vector3d(100, 64, -200);

    private static InstalledMods mods(Map<String, String> versions) {
        return versions::get;
    }

    @Test
    void sableIsReadOnlyBesideACompanionFromOneSixUpToTwo() {
        assertTrue(Sable.of(mods(Map.of(Sable.MOD_ID, "2.0.6", Sable.COMPANION_ID, "1.6.0"))).on());
        assertTrue(Sable.of(mods(Map.of(Sable.MOD_ID, "2.1.0", Sable.COMPANION_ID, "1.9.3"))).on());
        assertFalse(Sable.of(mods(Map.of(Sable.MOD_ID, "2.0.0", Sable.COMPANION_ID, "1.5.2"))).on());
        assertFalse(Sable.of(mods(Map.of(Sable.MOD_ID, "3.0.0", Sable.COMPANION_ID, "2.0.0"))).on());
        assertFalse(Sable.of(mods(Map.of(Sable.MOD_ID, "2.0.6"))).on(), "Sable without its companion");
        assertFalse(Sable.of(mods(Map.of(Sable.COMPANION_ID, "1.6.0"))).on(), "the companion alone, with no ships");
    }

    @Test
    void whyShipsAreReadOrNotIsSaid() {
        assertEquals("Sable absent", Sable.of(mods(Map.of())).describe());
        assertEquals("Sable 2.0.6 with its companion 1.6.0",
            Sable.of(mods(Map.of(Sable.MOD_ID, "2.0.6", Sable.COMPANION_ID, "1.6.0"))).describe());
        assertTrue(Sable.of(mods(Map.of(Sable.MOD_ID, "2.0.0", Sable.COMPANION_ID, "1.5.2"))).describe()
            .contains("not read"));
    }

    @Test
    void untilAFrameInALevelHasReadTheShipsNoneIsFound() {
        Sable sable = Sable.of(mods(Map.of(Sable.MOD_ID, "2.0.6", Sable.COMPANION_ID, "1.6.0")));
        assertTrue(sable.near().isEmpty(), "before any frame");
        assertFalse(sable.inPlotGrid(ROTATION_POINT.x, ROTATION_POINT.z));
        assertNull(sable.holding(ROTATION_POINT.x, ROTATION_POINT.z));
        sable.frame(null, 0, 0, 0);
        assertTrue(sable.near().isEmpty(), "no level, no ships");
        assertTrue(sable.on(), "a frame without a level asks Sable nothing");
    }

    @Test
    void aShipsRotationPointIsDrawnAtItsPosition() {
        Matrix4d plotToWorld = Sable.plotToWorld(POSITION, new Quaterniond(), ROTATION_POINT, new Matrix4d());
        Vector3d drawn = plotToWorld.transformPosition(new Vector3d(ROTATION_POINT).add(1, 2, 3));
        assertEquals(POSITION.x + 1, drawn.x, CLOSE);
        assertEquals(POSITION.y + 2, drawn.y, CLOSE);
        assertEquals(POSITION.z + 3, drawn.z, CLOSE);
    }

    @Test
    void aTurnedShipTurnsItsBlocksAboutItsRotationPoint() {
        Quaterniond quarterTurn = new Quaterniond().rotateY(Math.PI / 2);
        Matrix4d plotToWorld = Sable.plotToWorld(POSITION, quarterTurn, ROTATION_POINT, new Matrix4d());
        Vector3d drawn = plotToWorld.transformPosition(new Vector3d(ROTATION_POINT).add(4, 0, 0));
        assertEquals(POSITION.x, drawn.x, CLOSE);
        assertEquals(POSITION.z - 4, drawn.z, CLOSE, "a quarter turn about y takes east to north");
    }

    @Test
    void aShipsWorldBoxTurnsBackIntoTheBlocksOfItsPlot() {
        Matrix4d plotToWorld = Sable.plotToWorld(POSITION, new Quaterniond(), ROTATION_POINT, new Matrix4d());
        double[] world = {POSITION.x - 3.5, POSITION.y - 0.5, POSITION.z - 2.5, POSITION.x + 2.5, POSITION.y + 1.5,
            POSITION.z + 1.5};
        assertArrayEquals(new int[] {20_480_005, 100, 20_480_010, 20_480_010, 101, 20_480_013},
            Sable.plotBox(plotToWorld, world), "its blocks' far faces are the box's most corner");
    }

    @Test
    void aTurnedShipsBoxInItsPlotGrowsRoundItsBlocks() {
        Quaterniond eighthTurn = new Quaterniond().rotateY(Math.PI / 4);
        Matrix4d plotToWorld = Sable.plotToWorld(POSITION, eighthTurn, ROTATION_POINT, new Matrix4d());
        double[] world = {POSITION.x - 2, POSITION.y - 0.5, POSITION.z - 2, POSITION.x + 2, POSITION.y + 0.5,
            POSITION.z + 2};
        int[] plot = Sable.plotBox(plotToWorld, world);
        assertTrue(plot[3] - plot[0] + 1 > 4, "wider than the world box, turned an eighth");
        assertEquals(100, plot[1]);
        assertEquals(100, plot[4]);
    }

    @Test
    void theDistanceToAShipIsToTheNearestPointOfItsBox() {
        double[] box = {0, 0, 0, 10, 4, 10};
        assertEquals(0, Sable.distanceToBox(5, 2, 5, box), CLOSE, "inside it");
        assertEquals(3, Sable.distanceToBox(13, 2, 5, box), CLOSE);
        assertEquals(5, Sable.distanceToBox(-3, 8, 5, box), CLOSE);
    }
}
