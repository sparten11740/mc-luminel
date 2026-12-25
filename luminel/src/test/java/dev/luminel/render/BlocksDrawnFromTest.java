package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * From 1.21.11 up to 26.3 a write maps a light block's buffer without waiting for the GPU, so the renderer rotates a
 * block's ring past the buffer a draw read before writing it again. What binds the blocks counts them as drawn from.
 * Read from the 1.21.11 tree's source, as no GPU is to be had here.
 */
class BlocksDrawnFromTest {
    /** A bind of a block's buffer as last written, however the block is named. */
    private static final Pattern BOUND = Pattern.compile("uniforms\\.get\\([^)]*\\)\\.currentBuffer\\(\\)");

    @Test
    void whatBindsTheBlocksCountsThemDrawnFrom() throws IOException {
        String renderer = renderer();
        assertEquals(1, BOUND.matcher(renderer).results().count(), "only bindBlocks binds them");
        String binds = SceneReadTest.body(renderer, "void bindBlocks(RenderPass drawn, List<Block> blocks) {");
        assertTrue(BOUND.matcher(binds).find() && binds.contains("drawnFrom.addAll(blocks);"),
            "and counts those it binds");
    }

    @Test
    void aWriteRotatesPastABlockDrawnFromBeforeMappingIt() throws IOException {
        String write = SceneReadTest.body(renderer(), "public void write(Block block, ByteBuffer written) {");
        String rotate = String.join("\n",
            "        MappableRingBuffer ring = uniforms.computeIfAbsent(block, DepthLightRenderer::buffer);",
            "        if (drawnFrom.remove(block)) {",
            "            ring.rotate();",
            "        }");
        assertTrue(write.contains(rotate), "a write rotates past a block drawn from");
        assertTrue(write.indexOf(rotate) < write.indexOf("mapBuffer(ring.currentBuffer()")
            && write.indexOf(rotate) < write.indexOf("ring.currentBuffer().map("), "rotated before it is mapped");
    }

    /** The renderer's source, its line ends as LF whatever the checkout made them. */
    private static String renderer() throws IOException {
        return Files.readString(Path.of(System.getProperty("luminel.sources"))
            .resolve("1.21.11/java/dev/luminel/render/DepthLightRenderer.java")).replace("\r\n", "\n");
    }
}
