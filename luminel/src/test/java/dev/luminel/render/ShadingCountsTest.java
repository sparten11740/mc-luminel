package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * The frames counted by each light shader for the status: by name, those at half the resolution, through windows each
 * reader keeps, which a peek leaves open and a take opens afresh, one reader's read cutting no other's.
 */
class ShadingCountsTest {
    @Test
    void eachShadersFramesAreSaidByNameWithThoseAtHalf() {
        ShadingCounts counts = new ShadingCounts();
        ShadingCounts.Window window = counts.window();
        counts.count(DepthGpu.Shading.STAND_IN, false);
        counts.count(DepthGpu.Shading.STAND_IN, true);
        counts.count(DepthGpu.Shading.STAND_IN_FADING, false);
        counts.count(DepthGpu.Shading.SKY_YIELD, true);
        assertEquals("plain 0, sky 1 (1 at half), stand-in 2 (1 at half), stand-in per light 0, stand-in fading 1,"
            + " stand-in fading per light 0", window.take());
    }

    @Test
    void aWindowCountsFromWhenItOpensAndAfreshOnceTakenButNotOncePeekedAt() {
        ShadingCounts counts = new ShadingCounts();
        counts.count(DepthGpu.Shading.PLAIN, false);
        ShadingCounts.Window window = counts.window();
        counts.count(DepthGpu.Shading.PLAIN, false);
        assertEquals("plain 1, sky 0, stand-in 0, stand-in per light 0, stand-in fading 0, stand-in fading per light 0",
            window.peek(), "from when it opened");
        counts.count(DepthGpu.Shading.STAND_IN, true);
        assertEquals("plain 1, sky 0, stand-in 1 (1 at half), stand-in per light 0, stand-in fading 0, stand-in fading"
            + " per light 0", window.take(), "still open after a peek");
        counts.count(DepthGpu.Shading.STAND_IN, false);
        assertEquals("plain 0, sky 0, stand-in 1, stand-in per light 0, stand-in fading 0, stand-in fading per light 0",
            window.take(), "afresh once taken");
    }

    @Test
    void oneReadersTakeCutsNoOtherReadersWindow() {
        ShadingCounts counts = new ShadingCounts();
        ShadingCounts.Window status = counts.window();
        ShadingCounts.Window playTests = counts.window();
        counts.count(DepthGpu.Shading.STAND_IN, false);
        status.take();
        counts.count(DepthGpu.Shading.STAND_IN, false);
        assertEquals("plain 0, sky 0, stand-in 2, stand-in per light 0, stand-in fading 0, stand-in fading per light 0",
            playTests.take());
        assertEquals("plain 0, sky 0, stand-in 1, stand-in per light 0, stand-in fading 0, stand-in fading per light 0",
            status.take());
    }
}
