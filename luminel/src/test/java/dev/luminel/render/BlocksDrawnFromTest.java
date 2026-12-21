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
 * block's ring past the buffer a draw read before writing it again. Every bind of the blocks counts them as drawn from,
 * the particles' and the hand's too. Read from the 1.21.11 tree's source, as no GPU is to be had here.
 */
class BlocksDrawnFromTest {
    /** A bind of a block's buffer as last written, however the block is named. */
    private static final Pattern BOUND = Pattern.compile("uniforms\\.get\\([^)]*\\)\\.currentBuffer\\(\\)");

    @Test
    void everyBindOfTheBlocksCountsThemDrawnFromTheParticlesAndTheHandsToo() throws IOException {
        String renderer = renderer();
        assertEquals(2, BOUND.matcher(renderer).results().count(), "only the main pass and bindLights bind them");
        String mainPass = SceneReadTest.body(renderer, "private void draw(RenderTarget target, Pass pass,");
        assertTrue(BOUND.matcher(mainPass).find() && mainPass.contains("drawnFrom.addAll(Block.WITHOUT_SHIPS);"),
            "the main pass counts the blocks it binds");
        String bindLights = SceneReadTest.body(renderer, "private void bindLights(");
        assertTrue(BOUND.matcher(bindLights).find() && bindLights.contains("for (Block block : Block.LIT_POINTS) {"),
            "bindLights binds the blocks the lit points read");
        assertTrue(bindLights.contains("drawnFrom.addAll(Block.LIT_POINTS);"), "bindLights counts the blocks it binds");
        assertTrue(SceneReadTest.body(renderer, "private void bindParticles(").contains("bindLights(drawn, pipeline, "
            + "pass);"), "the particles bind the blocks through bindLights");
        assertTrue(SceneReadTest.body(renderer, "public boolean lightHand(Pass pass) {").contains("bindLights(drawn, "
            + "hand, pass);"), "the hand binds the blocks through bindLights");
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
