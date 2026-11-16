package dev.luminel.api;

import java.util.Objects;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * A frame of the level as Luminel has just laid its light on the picture, handed to what a mod gave
 * {@link LuminelApi#afterLights}: what is drawn now lies over the light and is not lit by it. The game's model-view
 * matrix holds {@link #view()} meanwhile, as while block entities are drawn. Luminel makes these; a mod may make one
 * for its own tests.
 */
public final class LitFrame {
    private final Matrix4fc view;
    private final double cameraX;
    private final double cameraY;
    private final double cameraZ;
    private final float partialTick;

    /** A frame seen through a copy of that view from that camera position, that far between two ticks. */
    public LitFrame(Matrix4fc view, double cameraX, double cameraY, double cameraZ, float partialTick) {
        this.view = new Matrix4f(Objects.requireNonNull(view, "view"));
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
        this.partialTick = partialTick;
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
}
