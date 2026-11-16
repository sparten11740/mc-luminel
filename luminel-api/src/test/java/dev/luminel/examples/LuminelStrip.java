package dev.luminel.examples;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SegmentLight;
import java.util.ArrayList;
import java.util.List;

/** An LED strip's lights: a segment light for each straight run, set as a whole from its block entity's client tick. */
final class LuminelStrip {
    /** How far the strip's light reaches from its nearest point, in blocks. */
    private static final float REACH = 6;

    private final LightGroup strip = LuminelApi.owner("mymod").group().lease(20);

    /**
     * One straight run of the strip: its ends in world blocks, the colour it shows at full brightness, 0xRRGGBB, and
     * how bright it is set, from 0 to 1.
     */
    record Run(double x1, double y1, double z1, double x2, double y2, double z2, int colour, float brightness) {
    }

    /**
     * Each client tick, seen or not: the strip's lights are exactly these, one a run in the runs' order, each facing
     * out of the face the strip lies on, (nx, ny, nz), so the room behind it stays dark.
     */
    void tick(List<Run> runs, double nx, double ny, double nz) {
        List<Light> lights = new ArrayList<>(runs.size());
        for (Run run : runs) {
            lights.add(SegmentLight.between(run.x1(), run.y1(), run.z1(), run.x2(), run.y2(), run.z2())
                .colour(run.colour()).intensity(run.brightness()).reach(REACH).facing(nx, ny, nz));
        }
        strip.set(lights);
    }

    /** As the strip's block entity is removed. */
    void removed() {
        strip.clear();
    }

    /** Whether the light of the run at that place in the list was drawn in the last frame. */
    boolean drawn(int run) {
        return strip.drawn(run);
    }
}
