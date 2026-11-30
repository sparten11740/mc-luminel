package dev.luminel.playtest;

import dev.blockpilot.api.Fields;
import dev.blockpilot.api.Row;
import dev.luminel.LuminelClient;
import dev.luminel.lights.DrawnLight;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import net.minecraft.client.Minecraft;

/**
 * What each frame hands the backend for the light at one place, recorded frame by frame while a play test watches, as
 * Blockpilot's {@code pixels} reads only the last frame before a tick.
 */
final class WatchedFrames implements LuminelClient.FrameWatcher {
    /** How near the place watched a light's end must lie to be the light watched, in blocks. */
    private static final double NEAR = 0.5;
    /** The most frames recorded, ten seconds at 60 frames a second. */
    private static final int MOST_FRAMES = 600;

    private final double x;
    private final double y;
    private final double z;
    /** Whether the backend showed a light in the frame it last drew, rather than holding it back. */
    private final Predicate<DrawnLight> showed;
    /** The sections the game light's textures held as read when the frame before was drawn, and its shader. */
    private final Supplier<String> grids;
    private final Supplier<String> shader;
    /**
     * What waited for the terrain to show it as the frame before was drawn, how far a light has taken over, and how
     * many frames the pass has been drawn in.
     */
    private final Supplier<String> waiting;
    private final ToDoubleFunction<DrawnLight> takenOver;
    private final LongSupplier lit;
    /** Whether the frame before drew a light where it was drawn before, not where it is set. */
    private final Predicate<DrawnLight> held;
    private final List<Fields> frames = new ArrayList<>();

    /**
     * Watches the light whose first end lies at that place, in world blocks, or else one whose second end does, the
     * colour it is handed there, whether the backend showed it, what the
     * game light's textures held as the frame before was drawn, the shader it was drawn by, what waited for the
     * terrain then, how far the light has taken its blocks over, how many frames the pass has been drawn in and
     * whether the frame before drew it where it was drawn before.
     */
    WatchedFrames(double x, double y, double z, Predicate<DrawnLight> showed, Supplier<String> grids,
        Supplier<String> shader, Supplier<String> waiting, ToDoubleFunction<DrawnLight> takenOver, LongSupplier lit,
        Predicate<DrawnLight> held) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.showed = showed;
        this.grids = grids;
        this.shader = shader;
        this.waiting = waiting;
        this.takenOver = takenOver;
        this.lit = lit;
        this.held = held;
    }

    /** Records the frame's partial tick and the light watched as handed, unless it is not among the frame's lights. */
    @Override
    public void frame(float partialTick, List<? extends DrawnLight> lights) {
        if (frames.size() >= MOST_FRAMES) {
            return;
        }
        DrawnLight watched = lights.stream().filter(light -> near(light.x1(), light.y1(), light.z1())).findFirst()
            .orElse(null);
        boolean first = watched != null;
        if (!first) {
            watched = lights.stream().filter(light -> near(light.x2(), light.y2(), light.z2())).findFirst()
                .orElse(null);
        }
        if (watched != null) {
            frames.add(describe(partialTick, watched).put("at_colour", String.format("%06x", first ? watched.colour()
                : watched.endColour())).put("showed", showed.test(watched)).put("grids", grids.get())
                .put("shader", shader.get()).put("waiting", waiting.get())
                .put("taken", takenOver.applyAsDouble(watched)).put("lit", lit.getAsLong())
                .put("lights", lights.size()).put("held", held.test(watched)));
        }
    }

    /** Whether a place lies within {@link #NEAR} of the place watched along each axis. */
    private boolean near(double atX, double atY, double atZ) {
        return Math.abs(atX - x) < NEAR && Math.abs(atY - y) < NEAR && Math.abs(atZ - z) < NEAR;
    }

    /** A row for each frame recorded, oldest first. */
    List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (int at = 0; at < frames.size(); at++) {
            rows.add(Row.of("f" + at, frames.get(at)));
        }
        return rows;
    }

    private static Fields describe(float partialTick, DrawnLight light) {
        Minecraft game = Minecraft.getInstance();
        return new Fields()
            .put("tick", game.level == null ? -1 : game.level.getGameTime())
            .put("partial", (double) partialTick)
            .put("colour", String.format("%06x", light.colour()))
            .put("end_colour", String.format("%06x", light.endColour()))
            .put("intensity", (double) light.intensity())
            .put("fade", (double) light.fade())
            .put("fading", light.fade() < 1F)
            .put("stands_in", light.standInBlocks().length);
    }
}
