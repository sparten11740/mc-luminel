package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * A frame's lights laid out for the one quad: a pixel finds every light that can reach it in its tile's list and none
 * of those far off, the entries name the lights by their places after those reaching round the camera, a tile lists
 * as many lights as crowd it, the quad holds every listed light's volume as far off as the farthest reaches, a pixel
 * outside every listed light's part of the screen is told so, and the texture is written in whole rows. The tests read
 * the texture and the frame's rows as the light shader does (luminel:lighting.glsl).
 */
class TiledLightsTest {
    /** How closely a slope or depth must match. */
    private static final float CLOSE = 1e-5F;
    /** Where the frame's rows hold the grid's rectangle, the listed lights' rectangle and the tiles' ints, in bytes. */
    private static final int GRID = 0;
    private static final int LISTED = 16;
    private static final int TILES = 32;

    private final TiledLights tiled = new TiledLights();

    @Test
    void aPixelFindsTheLightsThatReachItAndNotThoseFarOff() {
        tiled.clear();
        LightVolume left = listed(new Vector3f(-20, 0, -30), 4);
        LightVolume right = listed(new Vector3f(20, 0, -30), 4);
        tiled.lay();
        assertEquals(List.of(0), lightsAt(middleX(left), 0F));
        assertEquals(List.of(1), lightsAt(middleX(right), 0F));
        assertEquals(List.of(), lightsAt(0F, 0F), "between them, where neither reaches");
    }

    @Test
    void everyPlaceOfALightsVolumeListsIt() {
        tiled.clear();
        listed(new Vector3f(-20, 3, -30), 4);
        LightVolume light = listed(new Vector3f(4, -2, -25), 7);
        listed(new Vector3f(9, 9, -40), 5);
        tiled.lay();
        for (int step = 0; step <= 100; step++) {
            float x = light.leastX() + (light.mostX() - light.leastX()) * step / 100F;
            float y = light.leastY() + (light.mostY() - light.leastY()) * (100 - step) / 100F;
            assertTrue(lightsAt(x, y).contains(1), "listed at slopes " + x + ", " + y);
        }
    }

    @Test
    void theEntriesNameTheLightsAfterThoseRoundTheCamera() {
        tiled.clear();
        tiled.addRoundCamera();
        tiled.addRoundCamera();
        LightVolume ahead = listed(new Vector3f(0, 0, -30), 4);
        tiled.lay();
        assertEquals(3, tiled.lights());
        assertEquals(List.of(2), lightsAt(middleX(ahead), 0F), "the third in the lights' block");
        assertEquals(2, frame().getInt(TILES + 8), "two lights reach round the camera");
        ByteBuffer quad = quad();
        assertEquals(1F, quad.getFloat(20), "which has the quad cover the whole screen");
    }

    @Test
    void aTileListsAsManyLightsAsCrowdIt() {
        tiled.clear();
        for (int light = 0; light < LightBlocks.MAX_LIGHTS; light++) {
            listed(new Vector3f(0, 0, -30), 6);
        }
        tiled.lay();
        List<Integer> found = lightsAt(0F, 0F);
        assertEquals(LightBlocks.MAX_LIGHTS, found.size());
        assertEquals(LightBlocks.MAX_LIGHTS - 1, found.get(LightBlocks.MAX_LIGHTS - 1), "the last fits a byte");
    }

    @Test
    void theQuadHoldsEveryListedLightAsFarOffAsTheFarthestReaches() {
        tiled.clear();
        LightVolume near = listed(new Vector3f(-3, 0, -20), 4);
        LightVolume far = listed(new Vector3f(6, 2, -40), 8);
        tiled.lay();
        ByteBuffer quad = quad();
        assertEquals(Math.min(near.leastX(), far.leastX()), quad.getFloat(0), CLOSE);
        assertEquals(Math.min(near.leastY(), far.leastY()), quad.getFloat(4), CLOSE);
        assertEquals(Math.max(near.mostX(), far.mostX()), quad.getFloat(8), CLOSE);
        assertEquals(Math.max(near.mostY(), far.mostY()), quad.getFloat(12), CLOSE);
        assertEquals(far.depth(), quad.getFloat(16), CLOSE, "the quad stands beyond the farther light's reach");
        assertEquals(0F, quad.getFloat(20), "over part of the screen");
        assertEquals(1F, quad.getFloat(24), "a quad to draw");
    }

    @Test
    void aPixelOutsideEveryListedLightLooksNothingUp() {
        tiled.clear();
        LightVolume only = listed(new Vector3f(0, 0, -30), 4);
        tiled.lay();
        assertTrue(withinListed(0F, 0F));
        assertFalse(withinListed(only.mostX() + 0.01F, 0F));
        tiled.clear();
        tiled.addRoundCamera();
        tiled.lay();
        assertFalse(withinListed(0F, 0F), "no light is listed at all");
    }

    @Test
    void theTextureIsWrittenInWholeRows() {
        tiled.clear();
        listed(new Vector3f(0, 0, -30), 4);
        tiled.lay();
        ByteBuffer texels = ByteBuffer.allocateDirect(TiledLights.BYTES);
        int rows = tiled.writeTexture(texels);
        assertEquals(rows * TiledLights.WIDTH * TiledLights.TEXEL_BYTES, texels.position());
        assertEquals(TiledLights.COLUMNS * TiledLights.ROWS, frame().getInt(TILES + 12), "entries follow the tiles");
        assertTrue(rows < TiledLights.HEIGHT, "a few rows for a light");
    }

    /** Adds a point light listed by tile, at that place in view space with that reach; its volume. */
    private LightVolume listed(Vector3f at, float reach) {
        LightVolume volume = new LightVolume();
        assertTrue(volume.measure(at, at, reach));
        assertFalse(volume.wholeScreen());
        tiled.addListed(volume);
        return volume;
    }

    private static float middleX(LightVolume volume) {
        return (volume.leastX() + volume.mostX()) / 2F;
    }

    /** The frame's rows the tiles are looked up by. */
    private ByteBuffer frame() {
        ByteBuffer rows = ByteBuffer.allocateDirect(3 * 16).order(ByteOrder.nativeOrder());
        tiled.writeFrame(rows);
        assertEquals(rows.capacity(), rows.position());
        return rows;
    }

    private ByteBuffer quad() {
        ByteBuffer quad = ByteBuffer.allocateDirect(LightBlocks.QUAD_BYTES).order(ByteOrder.nativeOrder());
        tiled.writeQuad(quad);
        return quad;
    }

    /** Whether a pixel at those view slopes looks its tile up, as luminelInSlopes says. */
    private boolean withinListed(float x, float y) {
        ByteBuffer frame = frame();
        return x >= frame.getFloat(LISTED) && y >= frame.getFloat(LISTED + 4) && x <= frame.getFloat(LISTED + 8)
            && y <= frame.getFloat(LISTED + 12);
    }

    /** The lights a pixel at those view slopes finds listed, by their places in the lights' block, as the shader. */
    private List<Integer> lightsAt(float x, float y) {
        List<Integer> found = new ArrayList<>();
        if (!withinListed(x, y)) {
            return found;
        }
        ByteBuffer frame = frame();
        ByteBuffer texels = ByteBuffer.allocateDirect(TiledLights.BYTES);
        tiled.writeTexture(texels);
        int columns = frame.getInt(TILES);
        int rows = frame.getInt(TILES + 4);
        int column = tileAlong(x, frame.getFloat(GRID), frame.getFloat(GRID + 8), columns);
        int row = tileAlong(y, frame.getFloat(GRID + 4), frame.getFloat(GRID + 12), rows);
        int tile = (row * columns + column) * TiledLights.TEXEL_BYTES;
        int first = frame.getInt(TILES + 12) + (texels.get(tile) & 0xFF) + ((texels.get(tile + 1) & 0xFF) << 8);
        int count = (texels.get(tile + 2) & 0xFF) + ((texels.get(tile + 3) & 0xFF) << 8);
        for (int entry = first; entry < first + count; entry++) {
            found.add(texels.get(entry * TiledLights.TEXEL_BYTES) & 0xFF);
        }
        return found;
    }

    /** The column or row a slope falls in, as luminelTile works it out. */
    private static int tileAlong(float slope, float least, float most, int count) {
        return Math.clamp((int) Math.floor((slope - least) / (most - least) * count), 0, count - 1);
    }
}
