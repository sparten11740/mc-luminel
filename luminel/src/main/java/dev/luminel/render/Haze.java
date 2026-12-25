package dev.luminel.render;

import dev.luminel.Luminel;
import dev.luminel.backend.Frame;
import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/**
 * The beams of a frame's spot lights in the air, drawn once the level is: laid out as the frame's lights are drawn
 * ({@link HazeBlock}), then added up in a target of their own and screened into the picture ({@link HazeGpu}). A frame
 * without any makes, writes and draws nothing, and the target goes a few seconds after the last one with any.
 */
final class Haze {
    /** How long the target is kept after the last beam drawn, in nanoseconds. */
    private static final long KEPT_NANOS = 5_000_000_000L;
    /** The rows of texels beams are worked out in, about, whatever the screen's height. */
    private static final int ROWS = 270;

    /** What draws the beams. */
    private final HazeGpu gpu;
    /** How many times the game has loaded its resources, and at which of them the device refused to draw the beams. */
    private final IntSupplier loads;
    private int refusedAt = -1;
    private final HazeBlock layout;
    private final FreedWhenIdle target = new FreedWhenIdle(KEPT_NANOS);
    /** Whether beams are worked out at every pixel, the play tests' reference. */
    private boolean everyPixel;
    /** The block's bytes, made for the first frame with a beam. */
    private ByteBuffer block;
    /** The frame whose beams wait for the level, null for none, with its pass, its beams and its texels' spacing. */
    private Frame frame;
    private DepthGpu.Pass pass;
    private HazeBlock.Beams beams;
    private int spacing;
    /** Whether they are seen through water or glass in view. */
    private boolean through;
    /** Whether a light has asked for a beam since the game started. */
    private boolean asked;
    /** How many beams the frame last drawn held, and the size of the target they add up in, null while none is kept. */
    private int drawn;
    private String targetSize;

    /**
     * Draws by {@code gpu}, once refused only after the next load of the game's resources, which {@code loads} counts;
     * {@code glass} says whether a light reaches colored glass, and
     * {@code lacksRoom} whether a light that asks for shadows is drawn without.
     */
    Haze(HazeGpu gpu, IntSupplier loads, Predicate<DrawnLight> glass,
        Predicate<DrawnLight> lacksRoom) {
        layout = new HazeBlock(glass, lacksRoom);
        this.gpu = gpu;
        this.loads = loads;
    }

    /** Whether beams are drawn: the device has not refused to since the game last loaded its resources. */
    boolean draws() {
        return refusedAt != loads.getAsInt() && !gpu.refused();
    }

    /** Whether a light has asked for a beam since the game started, so that there may be one in any frame. */
    boolean asked() {
        return asked;
    }

    /** Has beams worked out at every pixel from the next frame, or as far apart as {@link #spacingFor} says. */
    void atEveryPixel(boolean every) {
        everyPixel = every;
    }

    /** How many pixels apart beams are worked out on a screen so high: every 4th at 1080, as many rows on any. */
    static int spacingFor(int height) {
        return Math.max(Math.round((float) height / ROWS), 1);
    }

    /**
     * Lays out the beams of a frame just lit by {@code lit}, {@code written} of {@code lights}, for {@link #draw}, once
     * their shaders are there: the rich ones by the plain shader while theirs compiles.
     */
    void lit(Frame lit, DepthGpu.Pass by, LightBlocks blocks, List<? extends DrawnLight> lights, int written,
        int roundCamera, HazeBlock.Screen screen) {
        if (lit.shaderPack() || !draws() || !anyHazed(lights)) {
            return;
        }
        asked = true;
        if (block == null) {
            block = ByteBuffer.allocateDirect(HazeBlock.BYTES).order(ByteOrder.nativeOrder());
        }
        spacing = everyPixel ? 1 : spacingFor(screen.height());
        beams = layout.write(block, blocks, lights, written, roundCamera, lit.cameraPos(), lit.modelView(), screen,
            spacing);
        // The richer shader is asked for with the first beam of any kind; without it the plain one draws all.
        if (!gpu.ready(true)) {
            beams = new HazeBlock.Beams(gpu.ready(false) ? beams.count() : 0, 0);
        }
        if (beams.count() > 0) {
            frame = lit;
            pass = by;
            targetSize = LightDetail.kept(screen.width(), spacing) + "x" + LightDetail.kept(screen.height(), spacing);
        }
    }

    private static boolean anyHazed(List<? extends DrawnLight> lights) {
        for (int place = 0; place < lights.size(); place++) {
            if (lights.get(place).haze() > 0) {
                return true;
            }
        }
        return false;
    }

    /** The frame whose beams wait for the level to be drawn, or null. */
    Frame waiting() {
        return frame;
    }

    /** Has the beams that wait seen through the water and glass in view. */
    void seeThrough() {
        through = true;
        HazeBlock.tellApart(block);
    }

    /** Has the beams that wait dimmed by how opaque what lies before them is; whether that can be told. */
    boolean emptyAlpha() {
        return gpu.emptyAlpha(frame);
    }

    boolean seesThrough() {
        return through;
    }

    /** The block of the beams that wait, to be written before {@link #draw}. */
    ByteBuffer block() {
        return block;
    }

    /** Once the level is drawn: draws the beams that wait for it, or frees their target once none has for a while. */
    void draw() {
        if (drawn > 0 && frame == null) {
            gpu.clock().forget();
        }
        drawn = 0;
        if (frame != null) {
            target.lit(System.nanoTime());
            gpu.clock().begin();
            try {
                gpu.draw(frame, pass, beams, spacing);
                drawn = beams.count();
            } catch (RuntimeException thrown) {
                // As a device wrapping the game's to check its calls refuses a target it did not make.
                refusedAt = loads.getAsInt();
                Luminel.LOGGER.warn("The device refused a target of the lights' beams in the air, so none is drawn"
                    + " until the game loads its resources again: {}", thrown.toString());
            }
            gpu.clock().end();
            forget();
            if (drawn == 0) {
                release();
            }
        } else if (target.held() && target.freeNow(System.nanoTime())) {
            release();
        }
        gpu.fillAlpha();
    }

    /** Lets a frame's beams go undrawn. */
    void forget() {
        frame = null;
        pass = null;
        through = false;
    }

    /** Frees what it keeps on the GPU. */
    void release() {
        forget();
        targetSize = null;
        gpu.release();
    }

    /** The passes' times on the GPU, or null while no beam is drawn. */
    String report() {
        return drawn == 0 ? null : gpu.clock().report();
    }

    /** How many beams the last frame held, and their target's size, null while none is kept, for the play tests. */
    int beamsDrawn() {
        return drawn;
    }

    String targetKept() {
        return targetSize;
    }
}
