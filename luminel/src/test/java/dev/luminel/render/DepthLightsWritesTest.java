package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.BlockCells;
import dev.luminel.lights.DrawnLight;
import dev.luminel.render.ShaderContract.Block;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The renderer skips a block or the tiles where they are as last written, and forgets what it wrote as it is released,
 * so a renderer made again (a resource reload, another backend and back) writes everything again. The tiles' textures
 * are made again only as the table of own blocks outgrows them.
 */
class DepthLightsWritesTest {
    /** Runs of a thousand blocks a light standing in lies in, enough to fill the own blocks' table. */
    private static final int FULL_TABLE_RUNS = 33;
    private final List<Block> written = new ArrayList<>();
    private final List<Made> made = new ArrayList<>();
    private final DepthLights lights = new DepthLights(gpu(), null, null, false);
    private final TiledLights tiles = new TiledLights();
    private final OwnBlocks table = new OwnBlocks();

    /** A texture the fake GPU made, its rows, how often it was written and whether it was closed. */
    private static final class Made implements DepthGpu.Texture {
        final int rows;
        int writes;
        boolean closed;

        Made(int rows) {
            this.rows = rows;
        }

        @Override
        public void write(int level, int x, int y, int width, int height, ByteBuffer texels) {
            assertTrue(y + height <= rows, height + " rows written into " + rows);
            writes++;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private DepthGpu gpu() {
        return (DepthGpu) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {DepthGpu.class},
            this::gpuCall);
    }

    /** Keeps the blocks written and the textures made; its clocks, as every other call, do nothing. */
    private Object gpuCall(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "write" -> written.add((Block) args[0]);
            case "texture" -> {
                Made texture = new Made((int) args[2]);
                made.add(texture);
                return texture;
            }
            case "clock", "translucentClock", "haze" -> {
                return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {method.getReturnType()},
                    DepthLightsWritesTest::nothing);
            }
            default -> {
            }
        }
        return nothing(proxy, method, args);
    }

    /** What a call doing nothing answers: false, zero or null, by what the method returns. */
    private static Object nothing(Object proxy, Method method, Object[] args) {
        Class<?> type = method.getReturnType();
        if (type == boolean.class) {
            return false;
        }
        return type == float.class ? (Object) 0F : type == int.class ? (Object) 0 : null;
    }

    private void writeEveryBlock() {
        for (Block block : Block.values()) {
            ByteBuffer bytes = ByteBuffer.allocateDirect(block.bytes());
            bytes.put(0, (byte) block.ordinal());
            lights.write(block, bytes);
        }
    }

    @Test
    void everyBlockIsWrittenAgainAfterRelease() {
        writeEveryBlock();
        assertEquals(List.of(Block.values()), written);
        written.clear();
        writeEveryBlock();
        assertEquals(List.of(), written, "unchanged");
        lights.release();
        writeEveryBlock();
        assertEquals(List.of(Block.values()), written, "into buffers made again");
    }

    @Test
    void skippedTilesKeepTheTextureLastWritten() {
        lights.uploadTiles(tiles, table);
        assertEquals(1, made.size());
        lights.uploadTiles(tiles, table);
        assertEquals(1, made.size(), "no turn of the ring taken");
        assertEquals(1, made.get(0).writes);
        assertSame(made.get(0), lights.tileTexture(), "the pass reads the one holding the tiles");
        lights.release();
        assertTrue(made.get(0).closed);
        lights.uploadTiles(tiles, table);
        assertEquals(2, made.size(), "made again");
        assertEquals(1, made.get(1).writes, "and written, though the tiles are as before");
        assertSame(made.get(1), lights.tileTexture());
    }

    @Test
    void theTexturesAreMadeAgainAtMostOnceForAGrownTableHoweverManyRowsTheTilesTakeNext() {
        fillTable();
        assertEquals(512, table.rows(), "the table at its largest");
        for (int bins = 0; bins <= DepthBins.COUNT; bins++) {
            cutBins(bins);
            lights.uploadTiles(tiles, table);
        }
        List<Integer> rows = made.stream().map(texture -> texture.rows).distinct().toList();
        assertTrue(rows.size() <= 2, "made again at most once, as the table outgrew them: rows " + rows);
        int grown = rows.get(rows.size() - 1);
        assertTrue(made.stream().noneMatch(texture -> texture.closed && texture.rows == grown), "and kept since");
    }

    /** Fills the table with the blocks of runs of lights standing in, round a camera at the origin. */
    private void fillTable() {
        List<DrawnLight> runsLaid = new ArrayList<>();
        List<double[]> ends = new ArrayList<>();
        for (int run = 0; run < FULL_TABLE_RUNS; run++) {
            ends.add(new double[] {-499.5, run + 0.5, 0.5, 499.5, run + 0.5, 0.5});
            runsLaid.add(new HeldEndsTest.Strip(ends.get(run), BlockCells.NONE, true));
        }
        table.frame(OwnBlocksTest.written(runsLaid, ends), 0, 0, 0);
    }

    /** Lays the tiles with a light round the camera reaching through the first so many bins, each cut into cells. */
    private void cutBins(int bins) {
        tiles.clear();
        if (bins > 0) {
            tiles.addRoundCamera();
            tiles.bin(0, 0F, (DepthBins.start(bins - 1) + DepthBins.start(bins)) / 2, false);
        }
        tiles.lay(new ScreenBounds());
        assertEquals(bins, tiles.binsCut());
    }
}
