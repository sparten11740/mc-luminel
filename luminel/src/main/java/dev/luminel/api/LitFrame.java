package dev.luminel.api;

import java.util.Objects;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * The frame Luminel has just laid its light on, handed to {@link LuminelApi#drawAfterLights}: what is drawn now lies
 * over the light, unlit by it: quads through {@link #beforeTranslucents()} and {@link #afterTranslucents()}, or
 * anything by the mod's own code, the game's model-view matrix holding {@link #view()} meanwhile, as while block
 * entities are drawn. The batches are named for when Luminel draws them where it can choose: on 26.3 without its
 * mixin and over a shader pack's picture both come after translucent blocks, as each says. A mod may make one for its
 * own tests, and read back the quads its drawing added.
 */
public final class LitFrame {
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

    /** A frame seen through a copy of {@code view}. */
    public LitFrame(Matrix4fc view, double cameraX, double cameraY, double cameraZ, float partialTick) {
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

    /** The level's view: takes a place in the world, less the camera's, into view space. */
    public Matrix4fc view() {
        return view;
    }

    /** Where the camera is in the world, east. */
    public double cameraX() {
        return cameraX;
    }

    /** Where the camera is in the world, up. */
    public double cameraY() {
        return cameraY;
    }

    /** Where the camera is in the world, south. */
    public double cameraZ() {
        return cameraZ;
    }

    /** How far the frame falls between two ticks, from 0 to 1. */
    public float partialTick() {
        return partialTick;
    }

    /**
     * Quads blended over the picture by their alpha, drawn back to front once every mod has been called, before
     * translucent blocks: water and glass tint them, and as they write no depth, even glass farther back covers a glow
     * hung in mid-air. Where Luminel draws once those are drawn (26.3 without its mixin, a shader pack's picture), they
     * go over them. From 0.1.0-alpha.24.
     */
    public LitQuads beforeTranslucents() {
        return before;
    }

    /**
     * Quads added to the picture, as strongly as their alpha says, drawn with {@link #beforeTranslucents()}: light that
     * never darkens what lies behind. From 0.1.0-alpha.24.
     */
    public LitQuads additiveBeforeTranslucents() {
        return additiveBefore;
    }

    /**
     * Quads blended as {@link #beforeTranslucents()} are, but drawn once translucent blocks are: a placement preview, a
     * selection box or a marker shows over water and stained glass, and stays hidden behind those nearer than it, as
     * behind any block, with Fabulous graphics too. Where Luminel draws once those are drawn (26.3 without its mixin, a
     * shader pack's picture), both batches go over them. From 0.1.0-alpha.24.
     */
    public LitQuads afterTranslucents() {
        return after;
    }

    /**
     * The quads of {@link #beforeTranslucents()}.
     *
     * @deprecated Named for when they are drawn now: use {@link #beforeTranslucents()}.
     */
    @Deprecated(since = "0.1.0-alpha.24")
    public LitQuads quads() {
        return before;
    }

    /**
     * The quads of {@link #additiveBeforeTranslucents()}.
     *
     * @deprecated Named for when they are drawn now: use {@link #additiveBeforeTranslucents()}.
     */
    @Deprecated(since = "0.1.0-alpha.24")
    public LitQuads additiveQuads() {
        return additiveBefore;
    }

    /**
     * The quads of {@link #afterTranslucents()}.
     *
     * @deprecated Named for when they are drawn now: use {@link #afterTranslucents()}.
     */
    @Deprecated(since = "0.1.0-alpha.24")
    public LitQuads overlayQuads() {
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
    }
}
