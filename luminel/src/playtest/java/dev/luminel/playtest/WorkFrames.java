package dev.luminel.playtest;

import dev.blockpilot.api.Fields;
import dev.blockpilot.api.Row;
import dev.luminel.LuminelClient;
import dev.luminel.lights.DrawnLight;
import dev.luminel.render.DepthLights;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;

/**
 * What each frame cost our renderer on the render thread and left to do, recorded frame by frame while a play test
 * times it, as the status gives only averages: how long the volumes, the mask and the stand-ins take to settle.
 */
final class WorkFrames implements LuminelClient.FrameWatcher {
    /** The most frames recorded, a minute at 60 frames a second. */
    private static final int MOST_FRAMES = 3600;
    private static final double NANOS_PER_MILLI = 1_000_000.0;

    /** The work of the frame drawn last, read as the next frame begins. */
    private final Supplier<DepthLights.FrameWork> work;
    private final List<Fields> frames = new ArrayList<>();

    WorkFrames(Supplier<DepthLights.FrameWork> work) {
        this.work = work;
    }

    /** Records the work of the frame drawn before this one, with the client tick it falls at. */
    @Override
    public void frame(float partialTick, List<? extends DrawnLight> lights) {
        if (frames.size() >= MOST_FRAMES) {
            return;
        }
        DepthLights.FrameWork last = work.get();
        Minecraft game = Minecraft.getInstance();
        frames.add(new Fields()
            .put("tick", game.level == null ? -1 : game.level.getGameTime())
            .put("lights", lights.size())
            .put("draw_ms", last.drawNanos() / NANOS_PER_MILLI)
            .put("volumes_ms", last.volumesNanos() / NANOS_PER_MILLI)
            .put("mask_ms", last.maskNanos() / NANOS_PER_MILLI)
            .put("standins_ms", last.standInsNanos() / NANOS_PER_MILLI)
            .put("at_work", last.atWork())
            .put("marked", last.marked())
            .put("planes", last.planes())
            .put("made", last.made())
            .put("settled", last.standInsSettled())
            .put("worked_out", last.workedOut()));
    }

    /** A row for each frame recorded, oldest first. */
    List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (int at = 0; at < frames.size(); at++) {
            rows.add(Row.of("f" + at, frames.get(at)));
        }
        return rows;
    }
}
