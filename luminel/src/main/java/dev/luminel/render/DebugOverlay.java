package dev.luminel.render;

import dev.luminel.api.BlockBox;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.Inspection;
import dev.luminel.lights.LightRegistry;

/**
 * The debug overlay {@code /luminel debug on} shows until turned off or the game restarts: each placed light near the
 * camera drawn in the world as lines, its point or stretch, its reach (a circle round a point, a box round a stretch),
 * its facing, a spot light's cone and its stand-in box, colored by how it stood in the last frame. Each version draws
 * the lines with what the game offers ({@code DebugLines}); nothing is asked of the registry while it is off.
 */
public final class DebugOverlay {
    /** How far from the camera lights are drawn, in blocks, and how many at most, the nearest. */
    private static final double RANGE = 48;
    private static final int MOST_LIGHTS = 64;
    /** Half the size of the cross marking a point or a stretch's end, in blocks. */
    private static final double MARK = 0.2;
    /** How long the line showing a light's facing is, in blocks. */
    private static final double FACING_LENGTH = 1;
    /** Line segments in a full circle, and lines drawn along a spot light's cone. */
    private static final int CIRCLE_STEPS = 32;
    private static final int CONE_LINES = 8;
    /** A box's edges, and how many of them run along each axis. */
    private static final int BOX_EDGES = 12;
    private static final int EDGES_ALONG_AXIS = 4;
    /** How near a unit vector may come to straight up before another is crossed with it for one at right angles. */
    private static final double NEARLY_UP = 0.9;
    /** The alpha of the overlay's lines, wholly opaque, as ARGB's top byte. */
    private static final int OPAQUE = 0xFF000000;

    private boolean on;

    /** Where a version draws a line of the overlay: from one place in the world to another, in an ARGB color. */
    @FunctionalInterface
    public interface Lines {
        void line(double x1, double y1, double z1, double x2, double y2, double z2, int argb);
    }

    public boolean on() {
        return on;
    }

    /** Shows the overlay from the next frame on, or not. */
    public void on(boolean show) {
        on = show;
    }

    /** Draws the lights near the last frame's camera, as the registry and the last frame's choice left them. */
    public void draw(LightRegistry registry, Lines lines) {
        for (Inspection.LightRow row : Inspection.lights(registry, null, MOST_LIGHTS).rows()) {
            if (row.distance() <= RANGE) {
                draw(row, lines);
            }
        }
    }

    private static void draw(Inspection.LightRow row, Lines lines) {
        DrawnLight light = row.light();
        int argb = OPAQUE | row.state().look().rgb();
        cross(lines, light.x1(), light.y1(), light.z1(), argb);
        double middleX = (light.x1() + light.x2()) / 2;
        double middleY = (light.y1() + light.y2()) / 2;
        double middleZ = (light.z1() + light.z2()) / 2;
        boolean stretch = light.x1() != light.x2() || light.y1() != light.y2() || light.z1() != light.z2();
        if (stretch) {
            lines.line(light.x1(), light.y1(), light.z1(), light.x2(), light.y2(), light.z2(), argb);
            cross(lines, light.x2(), light.y2(), light.z2(), argb);
            reachBox(lines, light, argb);
        } else if (!light.hasCone()) {
            circle(lines, middleX, middleY, middleZ, new double[] {1, 0, 0}, new double[] {0, 0, 1}, light.reach(),
                argb);
        }
        if (light.hasFacing()) {
            lines.line(middleX, middleY, middleZ, middleX + light.facingX() * FACING_LENGTH,
                middleY + light.facingY() * FACING_LENGTH, middleZ + light.facingZ() * FACING_LENGTH, argb);
        }
        if (light.hasCone()) {
            cone(lines, light, argb);
        }
        BlockBox standIn = light.standInBox();
        if (standIn != null) {
            box(lines, new double[] {standIn.minX(), standIn.minY(), standIn.minZ()},
                new double[] {standIn.maxX() + 1, standIn.maxY() + 1, standIn.maxZ() + 1}, argb);
        }
    }

    /** A small cross along the three axes at a place. */
    private static void cross(Lines lines, double x, double y, double z, int argb) {
        lines.line(x - MARK, y, z, x + MARK, y, z, argb);
        lines.line(x, y - MARK, z, x, y + MARK, z, argb);
        lines.line(x, y, z - MARK, x, y, z + MARK, argb);
    }

    /** The box round a stretch grown by its reach, which holds every place it lights. */
    private static void reachBox(Lines lines, DrawnLight light, int argb) {
        float reach = light.reach();
        double[] low = {Math.min(light.x1(), light.x2()) - reach, Math.min(light.y1(), light.y2()) - reach,
            Math.min(light.z1(), light.z2()) - reach};
        double[] high = {Math.max(light.x1(), light.x2()) + reach, Math.max(light.y1(), light.y2()) + reach,
            Math.max(light.z1(), light.z2()) + reach};
        box(lines, low, high, argb);
    }

    /** A box's twelve edges, from its least corner to its most. */
    private static void box(Lines lines, double[] low, double[] high, int argb) {
        for (int edge = 0; edge < BOX_EDGES; edge++) {
            int axis = edge / EDGES_ALONG_AXIS;
            int others = edge % EDGES_ALONG_AXIS;
            int corner = others & (1 << axis) - 1 | others >> axis << axis + 1;
            double[] at = boxCorner(low, high, corner);
            double[] to = boxCorner(low, high, corner | 1 << axis);
            lines.line(at[0], at[1], at[2], to[0], to[1], to[2], argb);
        }
    }

    /** A corner of a box, each of its three low bits picking the high side of an axis: x, y, z. */
    private static double[] boxCorner(double[] low, double[] high, int corner) {
        return new double[] {(corner & 1) == 0 ? low[0] : high[0], (corner & 2) == 0 ? low[1] : high[1],
            (corner & 4) == 0 ? low[2] : high[2]};
    }

    /** A spot light's outer cone, cut off at its reach: lines along it and the circle at its end. */
    private static void cone(Lines lines, DrawnLight light, int argb) {
        double[] aim = {light.facingX(), light.facingY(), light.facingZ()};
        double[] across = perpendicular(aim);
        double[] up = crossProduct(aim, across);
        double along = light.reach() * Math.cos(light.coneOuter());
        double radius = light.reach() * Math.sin(light.coneOuter());
        double endX = light.x1() + aim[0] * along;
        double endY = light.y1() + aim[1] * along;
        double endZ = light.z1() + aim[2] * along;
        for (int line = 0; line < CONE_LINES; line++) {
            double angle = 2 * Math.PI * line / CONE_LINES;
            double cos = Math.cos(angle) * radius;
            double sin = Math.sin(angle) * radius;
            lines.line(light.x1(), light.y1(), light.z1(), endX + across[0] * cos + up[0] * sin,
                endY + across[1] * cos + up[1] * sin, endZ + across[2] * cos + up[2] * sin, argb);
        }
        circle(lines, endX, endY, endZ, across, up, radius, argb);
    }

    /** A circle round a place in the plane of two unit vectors at right angles. */
    private static void circle(Lines lines, double x, double y, double z, double[] u, double[] v, double radius,
        int argb) {
        double lastX = x + u[0] * radius;
        double lastY = y + u[1] * radius;
        double lastZ = z + u[2] * radius;
        for (int step = 1; step <= CIRCLE_STEPS; step++) {
            double angle = 2 * Math.PI * step / CIRCLE_STEPS;
            double cos = Math.cos(angle) * radius;
            double sin = Math.sin(angle) * radius;
            double nextX = x + u[0] * cos + v[0] * sin;
            double nextY = y + u[1] * cos + v[1] * sin;
            double nextZ = z + u[2] * cos + v[2] * sin;
            lines.line(lastX, lastY, lastZ, nextX, nextY, nextZ, argb);
            lastX = nextX;
            lastY = nextY;
            lastZ = nextZ;
        }
    }

    /** A unit vector at right angles to a unit vector. */
    private static double[] perpendicular(double[] unit) {
        double[] other = Math.abs(unit[1]) < NEARLY_UP ? new double[] {0, 1, 0} : new double[] {1, 0, 0};
        double[] result = crossProduct(unit, other);
        double length = Math.sqrt(result[0] * result[0] + result[1] * result[1] + result[2] * result[2]);
        return new double[] {result[0] / length, result[1] / length, result[2] / length};
    }

    private static double[] crossProduct(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
}
