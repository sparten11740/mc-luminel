package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.render.ShaderContract.Block;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The renderer skips a block or the tiles where they are as last written, and forgets what it wrote as it is released,
 * so a renderer made again (a resource reload, another backend and back) writes everything again.
 */
class DepthLightsWritesTest {
    private final List<Block> written = new ArrayList<>();
    private final List<Made> made = new ArrayList<>();
    private final DepthLights lights = new DepthLights(gpu(), null, null, false);

    /** A texture the fake GPU made, with how often it was written and whether it was closed. */
    private static final class Made implements DepthGpu.Texture {
        int writes;
        boolean closed;

        @Override
        public void write(int x, int y, int width, int height, ByteBuffer texels) {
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
                Made texture = new Made();
                made.add(texture);
                return texture;
            }
            case "clock", "translucentClock" -> {
                return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {PassClock.class},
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
        lights.uploadTiles();
        assertEquals(1, made.size());
        lights.uploadTiles();
        assertEquals(1, made.size(), "no turn of the ring taken");
        assertEquals(1, made.get(0).writes);
        assertSame(made.get(0), lights.tileTexture(), "the pass reads the one holding the tiles");
        lights.release();
        assertTrue(made.get(0).closed);
        lights.uploadTiles();
        assertEquals(2, made.size(), "made again");
        assertEquals(1, made.get(1).writes, "and written, though the tiles are as before");
        assertSame(made.get(1), lights.tileTexture());
    }
}
