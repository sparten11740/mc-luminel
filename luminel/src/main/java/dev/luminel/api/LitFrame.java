package dev.luminel.api;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * One frame passed to {@link LuminelApi#drawAfterLights}. Submit quads inside the callback, on its thread. They
 * appear over the lighting and stay unlit. For your own geometry the game's model-view matrix holds {@link #view()},
 * as it does when drawing block entities.
 *
 * <p>In tests, create an empty frame with {@code TestLuminel.newFrame(x, y, z)} in the matching test kit.
 *
 * <p>Choose a batch by how the geometry should interact with water and glass. When Luminel draws over a finished
 * shader pack image or runs on 26.3 without its mixin, both batches follow translucent blocks.
 */
public final class LitFrame {
    /** The classes of the drawings logged for a quad that draws nothing, each said once. */
    private static final Set<String> CLEAR_QUADS_LOGGED = ConcurrentHashMap.newKeySet();

    private final Matrix4fc view;
    private final double cameraX;
    private final double cameraY;
    private final double cameraZ;
    private final float partialTick;
    private final QuadBudget budget = new QuadBudget();
    private final QuadBatch batch;
    private final QuadBatch overlayBatch;
    private final LitQuads before;
    private final LitQuads additiveBefore;
    private final LitQuads after;

    /** Creates a frame with a copy of the given non-null view matrix and the camera's world position in blocks. */
    LitFrame(Matrix4fc view, double cameraX, double cameraY, double cameraZ, float partialTick) {
        this.view = new Matrix4f(Objects.requireNonNull(view, "view"));
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
        this.partialTick = partialTick;
        batch = new QuadBatch(budget, cameraX, cameraY, cameraZ);
        overlayBatch = new QuadBatch(budget, cameraX, cameraY, cameraZ);
        before = new LitQuads(budget, batch, false);
        additiveBefore = new LitQuads(budget, batch, true);
        after = new LitQuads(budget, overlayBatch, false);
    }

    /** Returns the transform from camera-relative world coordinates to view space. */
    public Matrix4fc view() {
        return view;
    }

    /** Returns the camera's world X coordinate in blocks, increasing east. */
    public double cameraX() {
        return cameraX;
    }

    /** Returns the camera's world Y coordinate in blocks, increasing upward. */
    public double cameraY() {
        return cameraY;
    }

    /** Returns the camera's world Z coordinate in blocks, increasing south. */
    public double cameraZ() {
        return cameraZ;
    }

    /** Returns the fraction of a tick between the previous and current positions, from 0 to 1. */
    public float partialTick() {
        return partialTick;
    }

    /**
     * Alpha-blended quads for halos that water and glass should tint. They draw back to front without writing depth,
     * so even glass behind a floating halo can cover it.
     */
    public LitQuads beforeTranslucents() {
        return before;
    }

    /**
     * Adds color in proportion to alpha, so the glow can only brighten the background. Shares the batch and depth
     * order of {@link #beforeTranslucents()}.
     */
    public LitQuads additiveBeforeTranslucents() {
        return additiveBefore;
    }

    /**
     * Alpha-blended quads for previews or markers over water and glass. Nearer geometry can still hide them,
     * including with Fabulous graphics.
     */
    public LitQuads afterTranslucents() {
        return after;
    }

    /**
     * Hands the frame to one mod's drawing, whose quads start afresh; one it leaves short is dropped, and all of them
     * if it throws.
     */
    void call(Consumer<LitFrame> drawing) {
        budget.beginCall();
        batch.beginCall();
        overlayBatch.beginCall();
        try {
            drawing.accept(this);
        } catch (Throwable failure) {
            batch.dropCall();
            overlayBatch.dropCall();
            throw failure;
        } finally {
            batch.endCall();
            overlayBatch.endCall();
            budget.endCall();
        }
        if (batch.clearQuadInCall() || overlayBatch.clearQuadInCall()) {
            logClearQuadOnce(drawing.getClass().getName());
        }
    }

    /** Tells the log, the first time only for the drawing's class, that it added a quad that draws nothing. */
    private static void logClearQuadOnce(String drawing) {
        if (CLEAR_QUADS_LOGGED.add(drawing)) {
            LuminelApi.LOG.log(System.Logger.Level.WARNING, drawing + " added a quad whose four corners have alpha 0,"
                + " so it draws nothing: leave it out or give it an alpha; this is said once for the drawing's class.");
        }
    }
}
