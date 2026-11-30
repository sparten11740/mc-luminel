package dev.luminel.render;

/**
 * What the light shader's plane bound and the status take from the GPU, read once from its device: how finely it snaps
 * a triangle's corners, in subpixel bits, what its driver said of them, and the format the main target keeps its depth
 * in. Where the driver says nothing beyond OpenGL's floor, the bits are taken as nearly every GPU has them: a bound off
 * either way only hands crease pixels back to the shorter step, so the likeliest value serves best.
 */
public record GpuFacts(int subpixelBits, int driverBits, String depthFormat) {
    /** The subpixel bits taken where the driver does not say: 8, a 256th of a pixel, as most GPUs snap corners. */
    public static final int ASSUMED_SUBPIXEL_BITS = 8;
    /**
     * OpenGL's least subpixel bits, which a driver on hardware held to Direct3D 10's 8, as the game's OpenGL 3.2 needs,
     * says only by quoting that floor: a reading of it or fewer says nothing.
     */
    static final int LEAST_SUBPIXEL_BITS = 4;
    /** The driver's bits of a device that cannot be asked, as Vulkan's from 26.2. */
    static final int NOT_ASKED = -1;

    /** The facts of a device that cannot be asked how finely it snaps. */
    public static GpuFacts assumed(String depthFormat) {
        return new GpuFacts(ASSUMED_SUBPIXEL_BITS, NOT_ASKED, depthFormat);
    }

    /** The facts of a device whose driver says its subpixel bits, taken where it says more than OpenGL's floor. */
    public static GpuFacts read(int driverBits, String depthFormat) {
        int bits = driverBits > LEAST_SUBPIXEL_BITS ? driverBits : ASSUMED_SUBPIXEL_BITS;
        return new GpuFacts(bits, driverBits, depthFormat);
    }

    /** A depth format as the status says it: its bits, and whether they hold a float. */
    public static String depthFormat(int bits, boolean floating) {
        return bits + (floating ? " bits, float" : " bits");
    }

    /**
     * How far a plane's depths may miss a straight line for each step their depth slopes a pixel, across and up summed
     * ({@code luminel:depth_lights.glsl}'s planeSnap): a corner snapped up to half a subpixel step out puts a quad's
     * plane up to that share of the slope off, four times over across the three quads a second difference may span.
     */
    public float planeSnap() {
        return Math.scalb(4F, -(subpixelBits + 1));
    }

    /** What the status says of them, the driver's own bits where it said them and they were not taken. */
    public String said() {
        String driver = driverBits == NOT_ASKED ? "" : " (driver says " + driverBits + ")";
        return "subpixel bits " + subpixelBits + (subpixelBits == driverBits ? "" : ", assumed" + driver)
            + "; depth " + depthFormat;
    }
}
