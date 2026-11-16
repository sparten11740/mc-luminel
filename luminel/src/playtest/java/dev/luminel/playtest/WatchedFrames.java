package dev.luminel.playtest;

import dev.blockpilot.api.Fields;
import dev.blockpilot.api.Row;
import dev.luminel.LuminelClient;
import dev.luminel.backend.DrawnLight;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/**
 * The colour, intensity and fade each frame hands the backend for the light at one place, and the blocks it stands in
 * for, recorded frame by frame while a play test watches, with the client tick each frame falls in and how far between
 * two ticks: so that a check sees a light eased between ticks frame by frame, where Blockpilot's {@code pixels} reads
 * only the last frame before a tick.
 */
final class WatchedFrames implements LuminelClient.FrameWatcher {
    /** How near the place watched a light's first end must lie to be the light watched, in blocks. */
    private static final double NEAR = 0.5;
    /** The most frames recorded, ten seconds at 60 frames a second; the frames after them are not. */
    private static final int MOST_FRAMES = 600;

    private final double x;
    private final double y;
    private final double z;
    private final List<Fields> frames = new ArrayList<>();

    /** Watches the light whose first end lies at that place, in world blocks. */
    WatchedFrames(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    /** Records the frame's partial tick and the light watched as handed, unless it is not among the frame's lights. */
    @Override
    public void frame(float partialTick, List<? extends DrawnLight> lights) {
        if (frames.size() >= MOST_FRAMES) {
            return;
        }
        for (DrawnLight light : lights) {
            if (Math.abs(light.x1() - x) < NEAR && Math.abs(light.y1() - y) < NEAR && Math.abs(light.z1() - z) < NEAR) {
                frames.add(describe(partialTick, light));
                return;
            }
        }
    }

    /** A row for each frame recorded, oldest first. */
    List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (int at = 0; at < frames.size(); at++) {
            rows.add(Row.of("f" + at, frames.get(at)));
        }
        return rows;
    }

    /**
     * A frame as its row gives it: its client tick and partial tick, and the light's colour, intensity and fade, with
     * how many blocks it is handed standing in for.
     */
    private static Fields describe(float partialTick, DrawnLight light) {
        Minecraft game = Minecraft.getInstance();
        return new Fields()
            .put("tick", game.level == null ? -1 : game.level.getGameTime())
            .put("partial", (double) partialTick)
            .put("colour", String.format("%06x", light.colour()))
            .put("intensity", (double) light.intensity())
            .put("fade", (double) light.fade())
            .put("stands_in", light.standInBlocks().length);
    }
}
