package dev.luminel.lights;

import dev.luminel.api.Light;
import dev.luminel.api.LightHandle;
import dev.luminel.backend.DrawnLight;
import org.joml.Matrix4d;
import org.joml.Vector3d;

/**
 * A light placed through the API, as the registry keeps it and a backend draws it: the light as last set, its ends in
 * its group's own coordinates, those ends and its facing in the world this frame, and how it stands in the frame's
 * choice, its distance and rank and the fade it is drawn at. It goes on being drawn while it fades out after it is
 * removed.
 */
final class PlacedLight implements DrawnLight {
    final LightHandle handle;
    final Group group;
    private Light light;
    /** The two ends in the group's own coordinates (the world's, unless it follows a pose): x, y, z, then x, y, z. */
    private final double[] local = new double[6];
    /** The two ends and the facing in the world, as last placed; the ends in the same order. */
    private final double[] world = new double[6];
    private final Vector3d facing = new Vector3d();
    /** An end on its way through the pose, kept so that placing a light each frame makes nothing new. */
    private final Vector3d end = new Vector3d();
    /** Whether it holds one of the backend's places, drawn at its fade. */
    boolean drawn;
    /** Whether it is among the lights the frame chose to draw. */
    boolean chosen;
    float fade;
    /** Its square distance from the camera this frame, in square blocks, and how much it adds to the picture. */
    double distanceSquared;
    double contribution;
    /** Whether any of its reach may be in sight this frame. */
    boolean inSight;

    PlacedLight(LightHandle handle, Group group, Light light) {
        this.handle = handle;
        this.group = group;
        set(light);
        place(null);
    }

    /** Takes a new value: a map write, drawn from the next frame on. */
    void set(Light light) {
        this.light = light;
        LightKind.of(light).ends(light, local);
    }

    Light light() {
        return light;
    }

    /** Places the light in the world for this frame: by the pose given, or where it was put when there is none. */
    void place(Matrix4d localToWorld) {
        facing.set(light.facingX(), light.facingY(), light.facingZ());
        if (localToWorld == null) {
            System.arraycopy(local, 0, world, 0, local.length);
            return;
        }
        for (int at = 0; at < local.length; at += 3) {
            localToWorld.transformPosition(end.set(local[at], local[at + 1], local[at + 2]));
            world[at] = end.x;
            world[at + 1] = end.y;
            world[at + 2] = end.z;
        }
        if (light.hasFacing()) {
            localToWorld.transformDirection(facing).normalize();
        }
    }

    /**
     * Measures the light from the camera: its square distance from the nearest point of its stretch, and whether the
     * box round its reach may be in sight.
     */
    void measure(Viewpoint view) {
        double alongX = world[3] - world[0];
        double alongY = world[4] - world[1];
        double alongZ = world[5] - world[2];
        double lengthSquared = alongX * alongX + alongY * alongY + alongZ * alongZ;
        double t = 0;
        if (lengthSquared > 0) {
            double dot = (view.x() - world[0]) * alongX + (view.y() - world[1]) * alongY
                + (view.z() - world[2]) * alongZ;
            t = Math.min(Math.max(dot / lengthSquared, 0), 1);
        }
        double dx = world[0] + alongX * t - view.x();
        double dy = world[1] + alongY * t - view.y();
        double dz = world[2] + alongZ * t - view.z();
        distanceSquared = dx * dx + dy * dy + dz * dz;
        float reach = light.reach();
        inSight = view.sight().sees(Math.min(world[0], world[3]) - reach, Math.min(world[1], world[4]) - reach,
            Math.min(world[2], world[5]) - reach, Math.max(world[0], world[3]) + reach,
            Math.max(world[1], world[4]) + reach, Math.max(world[2], world[5]) + reach);
    }

    @Override
    public double x1() {
        return world[0];
    }

    @Override
    public double y1() {
        return world[1];
    }

    @Override
    public double z1() {
        return world[2];
    }

    @Override
    public double x2() {
        return world[3];
    }

    @Override
    public double y2() {
        return world[4];
    }

    @Override
    public double z2() {
        return world[5];
    }

    @Override
    public int colour() {
        return light.colour();
    }

    @Override
    public float intensity() {
        return light.intensity();
    }

    @Override
    public float reach() {
        return light.reach();
    }

    @Override
    public boolean hasFacing() {
        return light.hasFacing();
    }

    @Override
    public double facingX() {
        return facing.x;
    }

    @Override
    public double facingY() {
        return facing.y;
    }

    @Override
    public double facingZ() {
        return facing.z;
    }

    @Override
    public float fade() {
        return fade;
    }

    @Override
    public boolean shadows() {
        return group.shadows;
    }
}
