package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * Our renderer's tile grid laid over the screen ({@link ScreenBounds}), however far the lights reach past it: a tile
 * covers its own share of the screen, so a pixel tries only the lights meeting that share, and a light reaching past
 * the screen is listed in the edge tiles, where a position past the edge looks it up, as luminel:lighting.glsl does.
 */
class LightTilesTest {
    private static final int COLUMNS = 32;
    private static final int ROWS = 18;
    private static final int CAPACITY = 16;
    /** How closely a slope must match. */
    private static final float CLOSE = 1e-5F;
    /** The game's projection at a field of view of 70 degrees on a screen of 16 by 9. */
    private static final Matrix4f PROJECTION = new Matrix4f()
        .perspective((float) Math.toRadians(70), 16F / 9F, 0.05F, 512F);

    @Test
    void theGridIsLaidOverTheScreenHoweverFarTheLightsReachPastIt() {
        ScreenBounds screen = new ScreenBounds();
        screen.take(PROJECTION);
        LightTiles tiles = new LightTiles(COLUMNS, ROWS, CAPACITY, CAPACITY);
        LightVolume ahead = volume(new Vector3f(0, 0, -30), 2);
        LightVolume beyond = volume(new Vector3f(90, 0, -30), 2);
        tiles.add(ahead);
        tiles.add(beyond);
        tiles.lay(screen);
        assertTrue(beyond.leastX() > screen.mostX(), "the second light lies wholly past the screen's right edge");
        assertEquals(ahead.leastX(), tiles.leastX(), CLOSE, "the grid starts where the lights do, on the screen");
        assertEquals(screen.mostX(), tiles.mostX(), CLOSE, "and ends at the screen's edge, not past it");
        assertEquals(List.of(0), lightsAt(tiles, 0F, 0F), "the light straight ahead, at the screen's middle");
        assertEquals(List.of(), lightsAt(tiles, ahead.mostX() + 0.05F, 0F),
            "just past it, where a tile spread past the screen would list it too");
        assertEquals(List.of(1), lightsAt(tiles, (beyond.leastX() + beyond.mostX()) / 2F, 0F),
            "the light past the screen, found past it in the edge tiles");
    }

    @Test
    void withoutAScreenTheGridReachesAsFarAsTheLights() {
        LightTiles tiles = new LightTiles(COLUMNS, ROWS, CAPACITY, CAPACITY);
        LightVolume ahead = volume(new Vector3f(0, 0, -30), 2);
        LightVolume beyond = volume(new Vector3f(90, 0, -30), 2);
        tiles.add(ahead);
        tiles.add(beyond);
        tiles.lay(new ScreenBounds());
        assertEquals(ahead.leastX(), tiles.leastX(), CLOSE);
        assertEquals(beyond.mostX(), tiles.mostX(), CLOSE);
    }

    /** A light's volume, a point at a view-space place reaching so far. */
    private static LightVolume volume(Vector3f at, float reach) {
        LightVolume volume = new LightVolume();
        assertTrue(volume.measure(at, at, reach));
        return volume;
    }

    /** The lights a tile lists, by their number, for a pixel at those view slopes, as the shader looks its tile up. */
    private static List<Integer> lightsAt(LightTiles tiles, float slopeX, float slopeY) {
        int column = Math.clamp((int) Math.floor((slopeX - tiles.leastX()) / (tiles.mostX() - tiles.leastX())
            * tiles.columns()), 0, tiles.columns() - 1);
        int row = Math.clamp((int) Math.floor((slopeY - tiles.leastY()) / (tiles.mostY() - tiles.leastY())
            * tiles.rows()), 0, tiles.rows() - 1);
        int tile = row * tiles.columns() + column;
        List<Integer> found = new ArrayList<>();
        for (int at = 0; at < tiles.count(tile); at++) {
            found.add(tiles.light(tile, at));
        }
        return found;
    }
}
