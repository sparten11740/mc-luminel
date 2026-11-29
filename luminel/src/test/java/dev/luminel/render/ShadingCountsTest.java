package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The frames counted by each light shader for the status: by name, those at half the resolution, afresh once read. */
class ShadingCountsTest {
    @Test
    void eachShadersFramesAreSaidByNameWithThoseAtHalfAndCountedAfreshOnceRead() {
        ShadingCounts counts = new ShadingCounts();
        counts.count(DepthGpu.Shading.STAND_IN, false);
        counts.count(DepthGpu.Shading.STAND_IN, true);
        counts.count(DepthGpu.Shading.STAND_IN_FADING, false);
        counts.count(DepthGpu.Shading.SKY_YIELD, true);
        assertEquals("plain 0, sky 1 (1 at half), stand-in 2 (1 at half), stand-in per light 0, stand-in fading 1,"
            + " stand-in fading per light 0", counts.take());
        counts.count(DepthGpu.Shading.PLAIN, false);
        assertEquals("plain 1, sky 0, stand-in 0, stand-in per light 0, stand-in fading 0, stand-in fading per light 0",
            counts.take(), "counted afresh once read");
    }
}
