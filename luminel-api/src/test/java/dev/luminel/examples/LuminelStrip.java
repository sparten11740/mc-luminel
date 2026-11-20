package dev.luminel.examples;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SegmentLight;
import java.util.ArrayList;
import java.util.List;

/** A light strip: one segment light for each straight run. */
final class LuminelStrip {
    /** How far the light reaches from the strip, in blocks. */
    private static final float REACH = 6;

    private final LightGroup strip;

    /** The strip's lights belong to its level: Luminel clears them as the player leaves it, for good. */
    LuminelStrip(Level level) {
        strip = LuminelApi.owner("mymod").group(level).lease(20);
    }

    /** One straight run: its ends, its colour at each end at full brightness, and its brightness from 0 to 1. */
    record Run(double x1, double y1, double z1, double x2, double y2, double z2, int startColour, int endColour,
        float brightness) {
    }

    /** Each client tick: one light per run, facing out of the surface the strip lies on. */
    void tick(List<Run> runs, double nx, double ny, double nz) {
        List<Light> lights = new ArrayList<>(runs.size());
        for (Run run : runs) {
            lights.add(SegmentLight.between(run.x1(), run.y1(), run.z1(), run.x2(), run.y2(), run.z2())
                .colours(run.startColour(), run.endColour()).intensity(run.brightness()).reach(REACH)
                .facing(nx, ny, nz));
        }
        strip.set(lights);
    }

    /** As the block entity is removed. */
    void removed() {
        strip.clear();
    }

    /** Whether the run at that index was drawn this frame. */
    boolean drawn(int run) {
        return strip.drawn(run);
    }
}
