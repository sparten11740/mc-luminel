package dev.luminel.api;

import java.util.Objects;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * The frame Luminel has just laid its light on, handed to {@link LuminelApi#drawAfterLights}: what is drawn now lies
 * over the light, unlit by it: quads through {@link #quads()} and {@link #overlayQuads()}, or anything by the mod's
 * own code, the game's model-view matrix holding {@link #view()} meanwhile, as while block entities are drawn. A mod
 * may make one for its own tests, and read back the quads its drawing added.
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
    private final LitQuads quads;
    private final LitQuads additiveQuads;
    private final LitQuads overlayQuads;

    /** A frame seen through a copy of {@code view}. */
    public LitFrame(Matrix4fc view, double cameraX, double cameraY, double cameraZ, float partialTick) {
        this.view = new Matrix4f(Objects.requireNonNull(view, "view"));
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
        this.partialTick = partialTick;
        batch = new QuadBatch(budget, cameraX, cameraY, cameraZ);
        overlayBatch = new QuadBatch(budget, cameraX, cameraY, cameraZ);
        quads = new LitQuads(budget, batch, false);
        additiveQuads = new LitQuads(budget, batch, true);
        overlayQuads = new LitQuads(budget, overlayBatch, false);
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
     * Quads blended over the picture by their alpha, drawn back to front once every mod has been called. They go
     * ahead of translucent blocks and write no depth, so a glow hung in the air shows behind water or stained glass
     * farther back. Where Luminel draws once those are drawn (26.3 without its mixin, a shader pack's picture), they
     * go over them.
     */
    public LitQuads quads() {
        return quads;
    }

    /** Quads added to the picture, as strongly as their alpha says: light that never darkens what lies behind. */
    public LitQuads additiveQuads() {
        return additiveQuads;
    }

    /**
     * Quads blended over the picture as {@link #quads()} are, but drawn once translucent blocks are: a placement
     * preview, a selection box or a marker shows over water and stained glass, and stays hidden behind those nearer
     * than it, as behind any block, with Fabulous graphics too. Where Luminel draws once those are drawn (26.3
     * without its mixin, a shader pack's picture), {@code quads()} go over them as well.
     */
    public LitQuads overlayQuads() {
        return overlayQuads;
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
