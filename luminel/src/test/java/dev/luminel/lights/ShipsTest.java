package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Ship;
import java.util.List;
import java.util.UUID;
import org.joml.Matrix4d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Lights given at a block of a ship's plot, as a block entity aboard one of Sable's ships has its own position: drawn
 * where the ship shows that block this frame, turned with it; faded out where they were once no ship holds their
 * place; and placed by their group's pose where the group follows one, yet aboard the ship whose plot holds them, so
 * that a pose given in the plot's coordinates has the ship's blocks shadow its lights. Lights in the world, or in a
 * pose's own coordinates, are no ship's, and the level round a light aboard is its place in the plot.
 */
class ShipsTest {
    /** How close two coordinates must be to count as the same, in blocks. */
    private static final double CLOSE = 1e-9;
    /** Where the plot grid starts along x and z, in level blocks, as Sable's does. */
    private static final double PLOT_GRID = 20_480_000;
    /** A block of the ship's plot, and where the ship shows it in the world while it sits still. */
    private static final double PLOT_X = 20_481_034.5;
    private static final double PLOT_Y = 130.5;
    private static final double PLOT_Z = 20_481_034.5;
    private static final double SHOWN_X = 10;
    private static final double SHOWN_Y = 2;
    private static final double SHOWN_Z = -6;

    private LightRegistry registry;
    private LightGroup lamps;
    /** The ship holding the plot this frame, or null once it is gone. */
    private Ship ship;
    /** How many times the registry asked which ship holds a place. */
    private int asked;

    /** The tests' ships: the plot grid from {@link #PLOT_GRID} on, its one plot held by {@link #ship}. */
    private final Ships ships = new Ships() {
        @Override
        public boolean inPlotGrid(double x, double z) {
            return x >= PLOT_GRID && z >= PLOT_GRID;
        }

        @Override
        public Ship holding(double x, double z) {
            asked++;
            return ship;
        }
    };

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry(ships);
        lamps = LuminelApi.owner("mymod").group();
        ship = shipAt(new Matrix4d().translation(SHOWN_X - PLOT_X, SHOWN_Y - PLOT_Y, SHOWN_Z - PLOT_Z));
    }

    /** The ship, drawn this frame by that transform from its plot's blocks to the world's. */
    private static Ship shipAt(Matrix4d plotToWorld) {
        return new Ship(UUID.randomUUID(), 20_481_032, 128, 20_481_032, 20_481_036, 129, 20_481_036, plotToWorld);
    }

    @Test
    void aLightGivenInAShipsPlotIsDrawnWhereTheShipShowsIt() {
        lamps.add(SegmentLight.between(PLOT_X, PLOT_Y, PLOT_Z, PLOT_X + 2, PLOT_Y, PLOT_Z));
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        assertEquals(SHOWN_X, drawn.x1(), CLOSE);
        assertEquals(SHOWN_Y, drawn.y1(), CLOSE);
        assertEquals(SHOWN_Z, drawn.z1(), CLOSE);
        assertEquals(SHOWN_X + 2, drawn.x2(), CLOSE);
    }

    @Test
    void aLightAboardMovesAndTurnsWithItsShip() {
        lamps.add(PointLight.at(PLOT_X + 3, PLOT_Y, PLOT_Z).facing(1, 0, 0));
        TestEngine.frame(registry, 8, 0F);
        ship = shipAt(new Matrix4d().translation(SHOWN_X, SHOWN_Y, SHOWN_Z).rotateY(Math.PI / 2)
            .translate(-PLOT_X, -PLOT_Y, -PLOT_Z));
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        assertEquals(SHOWN_X, drawn.x1(), CLOSE);
        assertEquals(SHOWN_Z - 3, drawn.z1(), CLOSE, "a quarter turn about y takes east to north");
        assertEquals(-1, drawn.facingZ(), CLOSE);
    }

    @Test
    void itsShipGoneALightAboardFadesOutWhereItWas() {
        lamps.add(PointLight.at(PLOT_X, PLOT_Y, PLOT_Z));
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        ship = null;
        DrawnLight fading = TestEngine.tickAndFrame(registry, 8).get(0);
        assertEquals(2F / 3, fading.fade(), 1e-5F);
        assertEquals(SHOWN_X, fading.x1(), CLOSE, "where the ship last showed it");
        TestEngine.tickAndFrame(registry, 8);
        assertTrue(TestEngine.tickAndFrame(registry, 8).isEmpty());
    }

    @Test
    void aPoseGivenInAShipsPlotPlacesItsLightsYetLeavesThemAboard() {
        lamps.follow((partialTick, localToWorld) -> {
            localToWorld.translation(1 - PLOT_X, 0, -PLOT_Z);
            return true;
        });
        lamps.add(PointLight.at(PLOT_X, 5, PLOT_Z));
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        assertEquals(1, drawn.x1(), CLOSE, "where its pose puts it, not where the ship shows that block");
        assertEquals(5, drawn.y1(), CLOSE);
        assertSame(ship, drawn.ship(), "aboard the ship whose plot holds it, whose blocks shadow it");
        assertEquals(PLOT_X, drawn.inLevel().x1(), CLOSE, "the level round it is its place in the plot");
        assertEquals(PLOT_Z, drawn.inLevel().z1(), CLOSE);
    }

    @Test
    void aPoseInItsOwnCoordinatesLeavesItsLightsNoShips() {
        lamps.follow((partialTick, localToWorld) -> {
            localToWorld.translation(1, 0, 0);
            return true;
        });
        lamps.add(PointLight.at(2, 5, 0));
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        assertEquals(3, drawn.x1(), CLOSE);
        assertNull(drawn.ship());
        assertEquals(0, asked, "no ship is asked of a light given outside the plot grid");
        assertSame(drawn, drawn.inLevel());
    }

    @Test
    void aPosedLightGivenInAPlotNoShipHoldsIsStillPlacedByItsPose() {
        ship = null;
        lamps.follow((partialTick, localToWorld) -> {
            localToWorld.translation(1 - PLOT_X, 0, -PLOT_Z);
            return true;
        });
        lamps.add(PointLight.at(PLOT_X, 5, PLOT_Z));
        DrawnLight drawn = TestEngine.tickAndFrame(registry, 8).get(0);
        assertEquals(1, drawn.x1(), CLOSE);
        assertNull(drawn.ship());
        assertSame(drawn, drawn.inLevel(), "no ship's, so the level round it is where it is drawn");
    }

    @Test
    void aLightInTheWorldIsDrawnWhereItIsGiven() {
        lamps.add(PointLight.at(4, 5, 6));
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        assertEquals(4, drawn.x1(), CLOSE);
        assertEquals(0, asked);
        assertSame(drawn, drawn.inLevel(), "the level round it is where it is drawn");
    }

    @Test
    void theLevelRoundALightAboardIsItsPlaceInThePlot() {
        lamps.add(PointLight.at(PLOT_X, PLOT_Y, PLOT_Z).facing(0, 0, 1));
        ship = shipAt(new Matrix4d().translation(SHOWN_X, SHOWN_Y, SHOWN_Z).rotateY(Math.PI / 2)
            .translate(-PLOT_X, -PLOT_Y, -PLOT_Z));
        List<? extends DrawnLight> lights = TestEngine.frame(registry, 8, 0F);
        DrawnLight inLevel = lights.get(0).inLevel();
        assertEquals(PLOT_X, inLevel.x1(), CLOSE);
        assertEquals(PLOT_Y, inLevel.y2(), CLOSE);
        assertEquals(PLOT_Z, inLevel.z1(), CLOSE);
        assertEquals(1, inLevel.facingZ(), CLOSE, "its facing as given, not turned with the ship");
        assertEquals(lights.get(0).colour(), inLevel.colour());
        assertSame(inLevel, lights.get(0).inLevel(), "the same object every frame");
    }
}
