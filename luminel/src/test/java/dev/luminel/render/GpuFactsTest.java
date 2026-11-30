package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * The GPU's facts as the plane bound and the status take them: the snap derived from the subpixel bits, a driver that
 * says no more than OpenGL's floor, or a device that cannot be asked, taken as snapping to a 256th of a pixel, and what
 * the status line says.
 */
class GpuFactsTest {
    @Test
    void cornersSnappedToA256thOfAPixelGiveA128thOfTheSlope() {
        assertEquals(1F / 128F, GpuFacts.read(8, "24 bits").planeSnap());
    }

    @Test
    void fewerSubpixelBitsOnlyLoosenTheBound() {
        assertEquals(1F / 16F, GpuFacts.read(5, "24 bits").planeSnap(), "a 32nd of a pixel");
        for (int bits = 5; bits < 12; bits++) {
            assertEquals(2F * GpuFacts.read(bits + 1, "").planeSnap(), GpuFacts.read(bits, "").planeSnap(),
                "a bit fewer, twice the share of the slope");
        }
    }

    @Test
    void aDriverQuotingOpenGLsFloorIsTakenAsSnappingToA256thOfAPixel() {
        assertEquals(8, GpuFacts.read(4, "").subpixelBits(), "OpenGL's least, the floor a driver quotes");
        assertEquals(8, GpuFacts.read(0, "").subpixelBits(), "no answer");
        assertEquals(5, GpuFacts.read(5, "").subpixelBits(), "more than the floor, taken as said");
        assertEquals(8, GpuFacts.assumed("format DEPTH32").subpixelBits(), "a device that cannot be asked");
        assertEquals(GpuFacts.read(8, "").planeSnap(), GpuFacts.read(4, "").planeSnap());
    }

    @Test
    void theStatusSaysTheBitsTheDriversOwnAndTheDepth() {
        assertEquals("subpixel bits 8; depth 24 bits", GpuFacts.read(8, GpuFacts.depthFormat(24, false)).said());
        assertEquals("subpixel bits 5; depth 24 bits", GpuFacts.read(5, GpuFacts.depthFormat(24, false)).said());
        assertEquals("subpixel bits 8, assumed (driver says 4); depth 32 bits, float",
            GpuFacts.read(4, GpuFacts.depthFormat(32, true)).said());
        assertEquals("subpixel bits 8, assumed; depth format D32_FLOAT", GpuFacts.assumed("format D32_FLOAT").said());
    }
}
