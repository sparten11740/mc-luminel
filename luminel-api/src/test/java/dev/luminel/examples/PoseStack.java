package dev.luminel.examples;

import org.joml.Matrix4f;

/** A stand-in for Minecraft's pose stack, with the members the examples read: the transform on top of it. */
class PoseStack {
    private final Pose last = new Pose();

    public Pose last() {
        return last;
    }

    /** A stand-in for an entry of the stack, with its transform. */
    static final class Pose {
        private final Matrix4f pose = new Matrix4f();

        public Matrix4f pose() {
            return pose;
        }
    }
}
