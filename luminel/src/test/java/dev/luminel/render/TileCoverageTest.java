package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Checks every word the depth shader reads against uncapped ordered lists, including the lights present everywhere. */
class TileCoverageTest {
    private static final int LIMIT = LightBlocks.MAX_LIGHTS;
    private static final int TILES = TiledLights.COLUMNS * TiledLights.ROWS;
    private final TiledLights depth = new TiledLights();
    private final LightTiles lists = new LightTiles(TiledLights.COLUMNS, TiledLights.ROWS, LIMIT, LIMIT);
    private final Random random = new Random(347);

    @Test
    void tilesMatchAtWordBoundariesAcrossDenseSparseAndEmptyFrames() {
        ScreenBounds screen = new ScreenBounds();
        checkFrames(screen);
        screen.take(new Matrix4f().perspective((float) Math.toRadians(70), 16F / 9F, 0.05F, 1000F));
        checkFrames(screen);
    }

    private void checkFrames(ScreenBounds screen) {
        for (int round : new int[] {0, 1, 31, 32, 33, 127, 224, 255, LIMIT}) {
            compare(screen, round, LIMIT - round, false);
            compare(screen, round, LIMIT - round, true);
            compare(screen, round, (LIMIT - round) / 5, false);
            compare(screen, round, 0, false);
        }
    }

    private void compare(ScreenBounds screen, int round, int listed, boolean dense) {
        lists.clear();
        depth.clear();
        for (int at = 0; at < listed; at++) {
            Vector3f center = dense ? new Vector3f(0, 0, -30)
                : new Vector3f(random.nextFloat(-100, 100), random.nextFloat(-70, 70), -30);
            LightVolume light = new LightVolume();
            assertTrue(light.measure(center, center, dense ? 25 : random.nextFloat(1, 12)));
            lists.add(light);
            depth.addListed(light);
        }
        for (int at = 0; at < round; at++) {
            depth.addRoundCamera();
        }
        lists.lay(screen);
        depth.lay(screen);
        ByteBuffer bytes = ByteBuffer.allocateDirect(Integer.BYTES + TiledLights.BYTES);
        bytes.position(Integer.BYTES);
        assertEquals(TiledLights.HEIGHT, depth.writeTexture(bytes));
        assertEquals(bytes.capacity(), bytes.position());
        int[] actual = new int[TILES * DepthBins.WORDS];
        bytes.flip().position(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(actual);
        assertArrayEquals(expected(round), actual);
    }

    private int[] expected(int round) {
        int[] words = new int[TILES * DepthBins.WORDS];
        for (int tile = 0; tile < TILES; tile++) {
            for (int at = 0; at < round + lists.count(tile); at++) {
                int light = at < round ? at : round + lists.light(tile, at - round);
                words[tile * DepthBins.WORDS + light / Integer.SIZE] |= 1 << (light % Integer.SIZE);
            }
        }
        return words;
    }
}
