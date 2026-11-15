package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Ship;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

/**
 * Which ship may shadow each light: a light aboard its own ship, a light in the world the nearest ship whose box in
 * the world meets its reach, none for a light without shadows, beyond shadows' reach or out of every ship's reach, each
 * ship named once; and a ship's transform back into its plot undoing its pose.
 */
class ShipShadowsTest {
    /** The camera, in the world. */
    private static final Vec3 CAMERA = new Vec3(0.5, 70.5, 0.5);
    /** The least block of the tests' plots, each ship 128 blocks along x from the one before. */
    private static final int PLOT_X = 20_480_000;
    private static final int PLOT_Y = 128;
    private static final int PLOT_Z = 20_480_000;

    private final ShipShadows shadows = new ShipShadows(new ShipGrids());

    @Test
    void aLightAboardIsShadowedByItsOwnShip() {
        Ship far = ship(0, 30, 64, 0);
        Ship own = ship(1, 200, 64, 0);
        DrawnLight aboard = new Light(200.5, 66.5, 2.5, 6, true, own);
        shadows.frame(List.of(far, own), List.of(aboard), new Vec3(195.5, 70.5, 0.5));
        assertSame(own, shadows.of(aboard));
        assertEquals(List.of(own), List.copyOf(shadows.ships()));
    }

    @Test
    void aLightInTheWorldIsShadowedByTheNearestShipItsReachMeets() {
        Ship west = ship(0, -12, 64, 0);
        Ship east = ship(1, 6, 64, 0);
        DrawnLight between = new Light(3.5, 66.5, 2.5, 12, true, null);
        DrawnLight beyond = new Light(30.5, 66.5, 2.5, 12, true, null);
        shadows.frame(List.of(west, east), List.of(between, beyond), CAMERA);
        assertSame(east, shadows.of(between), "both within its reach, the east ship's blocks 2.5 blocks off, the west's"
            + " 10.5");
        assertNull(shadows.of(beyond), "19.5 blocks past the east ship's, out of its reach of 12");
        assertEquals(List.of(east), List.copyOf(shadows.ships()));
    }

    @Test
    void noShipShadowsALightWithoutShadowsOrBeyondTheirReach() {
        Ship ship = ship(0, 60, 64, 0);
        DrawnLight through = new Light(58.5, 66.5, 2.5, 6, false, null);
        DrawnLight far = new Light(60.5, 66.5, 2.5, 6, true, ship);
        shadows.frame(List.of(ship), List.of(through, far), CAMERA);
        assertNull(shadows.of(through));
        assertNull(shadows.of(far), "60 blocks out, its reach ends past 48");
        assertEquals(0, shadows.ships().size());
    }

    @Test
    void eachShipIsNamedOnceAndClearedAway() {
        Ship ship = ship(0, 6, 64, 0);
        DrawnLight first = new Light(3.5, 66.5, 2.5, 6, true, null);
        DrawnLight second = new Light(4.5, 67.5, 1.5, 6, true, ship);
        shadows.frame(List.of(ship), List.of(first, second), CAMERA);
        assertEquals(1, shadows.ships().size());
        shadows.clear();
        assertNull(shadows.of(first));
        assertEquals(0, shadows.ships().size());
    }

    @Test
    void aShipsTransformBackIntoItsPlotUndoesItsPose() {
        Matrix4d plotToWorld = new Matrix4d().translation(12.25, 70.5, -3.75).rotateY(0.7).rotateX(0.3)
            .translate(-(PLOT_X + 2.5), -(PLOT_Y + 0.5), -(PLOT_Z + 2.5));
        Ship ship = new Ship(UUID.randomUUID(), PLOT_X, PLOT_Y, PLOT_Z, PLOT_X + 4, PLOT_Y, PLOT_Z + 4, plotToWorld);
        Vector3d block = new Vector3d(PLOT_X + 3.5, PLOT_Y + 1.5, PLOT_Z + 0.5);
        Vector3d back = shadows.worldToPlot(ship).transformPosition(plotToWorld.transformPosition(new Vector3d(block)));
        assertEquals(0, back.distance(block), 1e-6, "back at the same block of the plot");
    }

    /** A ship of a five by five deck, the {@code n}th plot's, drawn with its deck's corner block at that place. */
    private static Ship ship(int n, double x, double y, double z) {
        int plotX = PLOT_X + n * 128;
        Matrix4d plotToWorld = new Matrix4d().translation(x - plotX, y - PLOT_Y, z - PLOT_Z);
        return new Ship(UUID.randomUUID(), plotX, PLOT_Y, PLOT_Z, plotX + 4, PLOT_Y, PLOT_Z + 4, plotToWorld);
    }

    /** A point light as a backend is handed it, aboard a ship or not. */
    private record Light(double x1, double y1, double z1, float reach, boolean shadows, Ship ship)
        implements DrawnLight {
        @Override
        public double x2() {
            return x1;
        }

        @Override
        public double y2() {
            return y1;
        }

        @Override
        public double z2() {
            return z1;
        }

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
            return false;
        }

        @Override
        public double facingX() {
            return 0;
        }

        @Override
        public double facingY() {
            return 0;
        }

        @Override
        public double facingZ() {
            return 0;
        }

        @Override
        public float fade() {
            return 1F;
        }
    }
}
