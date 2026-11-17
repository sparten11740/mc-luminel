package dev.luminel.api;

import java.util.Objects;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * The frame Luminel has just laid its light on, handed to {@link LuminelApi#drawAfterLights}: what is drawn now lies
 * over the light, unlit by it: quads through {@link #quads()}, or anything by the mod's own code, the game's
 * model-view matrix holding {@link #view()} meanwhile, as while block entities are drawn. A mod may make one for its
 * own tests, and read back the quads its drawing added.
 */
public final class LitFrame {
    private final Matrix4fc view;
    private final double cameraX;
    private final double cameraY;
    private final double cameraZ;
    private final float partialTick;
    private final QuadBatch batch;
    private final LitQuads quads;
    private final LitQuads additiveQuads;

    /** A frame seen through a copy of {@code view}. */
    public LitFrame(Matrix4fc view, double cameraX, double cameraY, double cameraZ, float partialTick) {
        this.view = new Matrix4f(Objects.requireNonNull(view, "view"));
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
        this.partialTick = partialTick;
        batch = new QuadBatch(cameraX, cameraY, cameraZ);
        quads = new LitQuads(batch, false);
        additiveQuads = new LitQuads(batch, true);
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
     * Quads blended over the picture by their alpha, drawn once every mod has been called, in the order added. Before
     * Minecraft 26.3 they go ahead of translucent blocks and write no depth, so a glow hung in the air shows behind
     * water or stained glass farther back, and in front of it from 26.3.
     */
    public LitQuads quads() {
        return quads;
    }

    /** Quads added to the picture, as strongly as their alpha says: light that never darkens what lies behind. */
    public LitQuads additiveQuads() {
        return additiveQuads;
    }

    /** Hands the frame to one mod's drawing, whose quads start afresh; one it leaves short is dropped. */
    void call(Consumer<LitFrame> drawing) {
        batch.beginCall();
        try {
            drawing.accept(this);
        } finally {
            batch.endCall();
        }
    }
}
