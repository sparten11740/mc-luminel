package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Surface reads make progress even when each layer exhausts the budget. */
class SurfaceLayersTest {
    private final SurfaceLayers layers = new SurfaceLayers();

    @Test
    void aLayerPerFrameCompletesTheSection() {
        for (int layer = 0; layer < SectionSlots.SECTION_BLOCKS; layer++) {
            assertEquals(layer, layers.resume(1, 2, 3));
            assertEquals(layer + 1 < SectionSlots.SECTION_BLOCKS, layers.pause(layer, false, true));
        }
        assertEquals(0, layers.resume(1, 2, 3));
    }

    @Test
    void unfinishedStatesRetryTheirLayerAndChangesDiscardThePrefix() {
        layers.resume(1, 2, 3);
        assertTrue(layers.pause(5, true, true));
        assertEquals(5, layers.resume(1, 2, 3));
        layers.pause(5, false, true);
        layers.changed(1, 2, 3);
        assertEquals(0, layers.resume(1, 2, 3));
        layers.pause(7, false, true);
        assertEquals(0, layers.resume(1 + SectionWindow.SECTIONS, 2, 3));
    }
}
