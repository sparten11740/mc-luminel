package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * A frame's lights laid out for the one quad: a pixel finds every light that can reach it in its tile's set and none
 * far off, a tile holds as many as crowd it, the quad holds every listed light's volume, and the bins and the lights
 * standing in follow the mask's row. The tests read the texture and the frame's rows as luminel:light_blocks.glsl does.
 */
class TiledLightsTest {
    /** How closely a slope or depth must match. */
    private static final float CLOSE = 1e-5F;
    /** Where the frame's rows hold the grid's rectangle, the listed lights' rectangle and the tiles' ints, in bytes. */
    private static final int GRID = 0;
    private static final int LISTED = 16;
    private static final int TILES = 32;

    /** A screen no projection has told, so the grid is laid as wide as the lights reach. */
    private static final ScreenBounds UNKNOWN = new ScreenBounds();

    private final TiledLights tiled = new TiledLights();

    @Test
    void aPixelFindsTheLightsThatReachItAndNotThoseFarOff() {
        tiled.clear();
        LightVolume left = listed(new Vector3f(-20, 0, -30), 4);
        LightVolume right = listed(new Vector3f(20, 0, -30), 4);
        tiled.lay(UNKNOWN);
        assertEquals(List.of(0), lightsAt(middleX(left), 0F));
        assertEquals(List.of(1), lightsAt(middleX(right), 0F));
        assertEquals(List.of(), lightsAt(0F, 0F), "between them, where neither reaches");
    }

    @Test
    void everyPlaceALightReachesListsIt() {
        tiled.clear();
        listed(new Vector3f(-20, 3, -30), 4);
        Vector3f middle = new Vector3f(4, -2, -25);
        listed(middle, 7);
        listed(new Vector3f(9, 9, -40), 5);
        tiled.lay(UNKNOWN);
        Random random = new Random(11);
        for (int place = 0; place < 2000; place++) {
            Vector3f at = new Vector3f(random.nextFloat(-1, 1), random.nextFloat(-1, 1), random.nextFloat(-1, 1));
            if (at.lengthSquared() <= 1) {
                at.mul(7 + LightVolume.BOB_MARGIN).add(middle);
                assertTrue(lightsAt(at.x / -at.z, at.y / -at.z).contains(1), "listed at " + at);
            }
        }
    }

    @Test
    void aBallLeavesTheCornersOfItsRectangleOut() {
        tiled.clear();
        LightVolume ball = listed(new Vector3f(4, -2, -25), 7);
        tiled.lay(UNKNOWN);
        assertEquals(List.of(0), lightsAt(middleX(ball), (ball.leastY() + ball.mostY()) / 2F));
        assertEquals(List.of(), lightsAt(ball.leastX(), ball.leastY()));
        assertEquals(List.of(), lightsAt(ball.mostX(), ball.mostY()));
    }

    @Test
    void theEntriesNameTheLightsAfterThoseRoundTheCamera() {
        tiled.clear();
        tiled.addRoundCamera();
        tiled.addRoundCamera();
        LightVolume ahead = listed(new Vector3f(0, 0, -30), 4);
        tiled.lay(UNKNOWN);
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
        tiled.lay(UNKNOWN);
        List<Integer> found = lightsAt(0F, 0F);
        assertEquals(LightBlocks.MAX_LIGHTS, found.size());
        assertEquals(LightBlocks.MAX_LIGHTS - 1, found.get(LightBlocks.MAX_LIGHTS - 1), "the last fits a byte");
    }

    @Test
    void theQuadHoldsEveryListedLightAsFarOffAsTheFarthestReaches() {
        tiled.clear();
        LightVolume near = listed(new Vector3f(-3, 0, -20), 4);
        LightVolume far = listed(new Vector3f(6, 2, -40), 8);
        tiled.lay(UNKNOWN);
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
        tiled.lay(UNKNOWN);
        assertTrue(withinListed(0F, 0F));
        assertFalse(withinListed(only.mostX() + 0.01F, 0F));
        tiled.clear();
        tiled.addRoundCamera();
        tiled.lay(UNKNOWN);
        assertFalse(withinListed(0F, 0F), "no light is listed at all");
    }

    @Test
    void theTextureHoldsEveryTilesSetARowOfTilesARow() {
        tiled.clear();
        listed(new Vector3f(0, 0, -30), 4);
        tiled.lay(UNKNOWN);
        ByteBuffer texels = ByteBuffer.allocateDirect(TiledLights.BYTES);
        assertEquals(TiledLights.HEIGHT, tiled.writeTexture(texels));
        assertEquals(TiledLights.BYTES, texels.position());
        assertEquals(DepthBins.WORDS, frame().getInt(TILES + 12), "the words a tile's set takes");
        assertEquals(TiledLights.COLUMNS * DepthBins.WORDS, TiledLights.WIDTH);
    }

    @Test
    void theBinsAndTheLightsStandingInFollowTheMasksRow() {
        tiled.clear();
        tiled.addRoundCamera();
        listed(new Vector3f(0, 0, -30), 4);
        tiled.bin(0, -6F, 8F, true);
        tiled.bin(1, 25.75F, 34.25F, false);
        tiled.lay(UNKNOWN);
        ByteBuffer rows = ByteBuffer.allocateDirect(TiledLights.BINS_BYTES).order(ByteOrder.nativeOrder());
        tiled.writeBins(rows);
        assertEquals(TiledLights.BINS_BYTES, rows.position());
        int setBytes = DepthBins.WORDS * Integer.BYTES;
        assertEquals(1, rows.getInt(16 + DepthBins.bin(5F) * setBytes), "the light round the camera, near");
        assertEquals(2, rows.getInt(16 + DepthBins.bin(30F) * setBytes), "the light ahead, as far as it reaches");
        assertEquals(1, rows.getInt(DepthBins.BYTES), "the first stands in");
        tiled.holdBinsWhole(true);
        tiled.writeBins(rows.clear());
        assertEquals(0b11, rows.getInt(16 + (DepthBins.COUNT - 1) * setBytes), "held whole, every bin holds both");
        tiled.holdBinsWhole(false);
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

    /**
     * The lights a pixel at those view slopes finds by its tile, but those reaching round the camera, by their places
     * in the lights' block, as luminelLightWord finds them.
     */
    private List<Integer> lightsAt(float x, float y) {
        List<Integer> found = new ArrayList<>();
        if (!withinListed(x, y)) {
            return found;
        }
        ByteBuffer frame = frame();
        ByteBuffer texels = ByteBuffer.allocateDirect(TiledLights.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        tiled.writeTexture(texels);
        int columns = frame.getInt(TILES);
        int rows = frame.getInt(TILES + 4);
        int column = tileAlong(x, frame.getFloat(GRID), frame.getFloat(GRID + 8), columns);
        int row = tileAlong(y, frame.getFloat(GRID + 4), frame.getFloat(GRID + 12), rows);
        int words = frame.getInt(TILES + 12);
        for (int word = 0; word < words; word++) {
            int bits = texels.getInt(((row * columns + column) * words + word) * TiledLights.TEXEL_BYTES);
            addLights(found, word, bits, frame.getInt(TILES + 8));
        }
        return found;
    }

    /** The lights one word of a tile's set holds, those before {@code firstListed} reaching round the camera aside. */
    private static void addLights(List<Integer> found, int word, int bits, int firstListed) {
        for (int bit = 0; bit < Integer.SIZE; bit++) {
            int light = word * Integer.SIZE + bit;
            if ((bits >>> bit & 1) != 0 && light >= firstListed) {
                found.add(light);
            }
        }
    }

    /** The column or row a slope falls in, as luminelTile works it out. */
    private static int tileAlong(float slope, float least, float most, int count) {
        return Math.clamp((int) Math.floor((slope - least) / (most - least) * count), 0, count - 1);
    }
}
