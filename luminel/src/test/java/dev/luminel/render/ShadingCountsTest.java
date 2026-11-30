package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * The frames counted by each light shader for the status: by name, those at half the resolution, those split by
 * distance, through windows each reader keeps, which a peek leaves open and a take opens afresh, one reader's read
 * cutting no other's.
 */
class ShadingCountsTest {
    @Test
    void eachShadersFramesAreSaidByNameWithThoseAtHalf() {
        ShadingCounts counts = new ShadingCounts();
        ShadingCounts.Window window = counts.window();
        counts.count(DepthGpu.Shading.STAND_IN, false, false);
        counts.count(DepthGpu.Shading.STAND_IN, true, false);
        counts.count(DepthGpu.Shading.STAND_IN_FADING, false, false);
        counts.count(DepthGpu.Shading.SKY_YIELD, true, false);
        assertEquals("plain 0, sky 1 (1 at half), stand-in 2 (1 at half), stand-in per light 0, stand-in fading 1,"
            + " stand-in fading per light 0", window.take());
    }

    @Test
    void framesSplitByDistanceAreSaidLast() {
        ShadingCounts counts = new ShadingCounts();
        ShadingCounts.Window window = counts.window();
        counts.count(DepthGpu.Shading.STAND_IN_PER_LIGHT, true, true);
        counts.count(DepthGpu.Shading.STAND_IN_PER_LIGHT, false, false);
        counts.count(DepthGpu.Shading.STAND_IN_FADING_PER_LIGHT, false, true);
        assertEquals("plain 0, sky 0, stand-in 0, stand-in per light 2 (1 at half), stand-in fading 0,"
            + " stand-in fading per light 1, split by distance 2", window.take());
        counts.count(DepthGpu.Shading.STAND_IN_PER_LIGHT, false, false);
        assertEquals("plain 0, sky 0, stand-in 0, stand-in per light 1, stand-in fading 0, stand-in fading per light 0",
            window.take(), "said only where any were");
    }

    @Test
    void aWindowCountsFromWhenItOpensAndAfreshOnceTakenButNotOncePeekedAt() {
        ShadingCounts counts = new ShadingCounts();
        counts.count(DepthGpu.Shading.PLAIN, false, false);
        ShadingCounts.Window window = counts.window();
        counts.count(DepthGpu.Shading.PLAIN, false, false);
        assertEquals("plain 1, sky 0, stand-in 0, stand-in per light 0, stand-in fading 0, stand-in fading per light 0",
            window.peek(), "from when it opened");
        counts.count(DepthGpu.Shading.STAND_IN, true, false);
        assertEquals("plain 1, sky 0, stand-in 1 (1 at half), stand-in per light 0, stand-in fading 0, stand-in fading"
            + " per light 0", window.take(), "still open after a peek");
        counts.count(DepthGpu.Shading.STAND_IN, false, false);
        assertEquals("plain 0, sky 0, stand-in 1, stand-in per light 0, stand-in fading 0, stand-in fading per light 0",
            window.take(), "afresh once taken");
    }

    @Test
    void oneReadersTakeCutsNoOtherReadersWindow() {
        ShadingCounts counts = new ShadingCounts();
        ShadingCounts.Window status = counts.window();
        ShadingCounts.Window playTests = counts.window();
        counts.count(DepthGpu.Shading.STAND_IN, false, false);
        status.take();
        counts.count(DepthGpu.Shading.STAND_IN, false, false);
        assertEquals("plain 0, sky 0, stand-in 2, stand-in per light 0, stand-in fading 0, stand-in fading per light 0",
            playTests.take());
        assertEquals("plain 0, sky 0, stand-in 1, stand-in per light 0, stand-in fading 0, stand-in fading per light 0",
            status.take());
    }
}
