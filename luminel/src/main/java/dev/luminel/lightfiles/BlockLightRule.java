package dev.luminel.lightfiles;

import dev.luminel.api.Light;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * One light of a pack's file, for the states of a block it holds for (docs/block-lights.md): the property values it
 * asks for, its colour, intensity and reach (0 for the reach of the state's own light level), where in the block it
 * lies, written for a block facing north, its other end if it is a segment, the way it faces if any, the property it
 * turns with if any, and whether it stands in for the block's game light.
 */
record BlockLightRule(Map<String, Set<String>> when, int colour, float intensity, float reach, double[] at,
    double[] to, double[] facing, String rotateBy, boolean standIn) {
    /** A block's middle, which a light is turned about. */
    private static final double MIDDLE = 0.5;

    /**
     * The light of a state giving off that light level, whose properties {@code property} gives by name (null for one
     * it lacks); null where the rule does not hold for it, or would give a light of no reach.
     */
    StateLight forState(UnaryOperator<String> property, int emission) {
        for (Map.Entry<String, Set<String>> asked : when.entrySet()) {
            String value = property.apply(asked.getKey());
            if (value == null || !asked.getValue().contains(value)) {
                return null;
            }
        }
        float reaches = reach > 0 ? reach : emission;
        if (reaches <= 0) {
            return null;
        }
        String turned = rotateBy == null ? null : property.apply(rotateBy);
        double[] from = about(turn(fromMiddle(at), turned));
        Light light = to == null ? PointLight.at(from[0], from[1], from[2]) : segment(from, turned);
        light = light.colour(colour).intensity(intensity).reach(reaches).standingIn(standIn);
        if (facing != null) {
            double[] way = turn(facing, turned);
            light = light.facing(way[0], way[1], way[2]);
        }
        return new StateLight(light);
    }

    private Light segment(double[] from, String turned) {
        double[] end = about(turn(fromMiddle(to), turned));
        return SegmentLight.between(from[0], from[1], from[2], end[0], end[1], end[2]);
    }

    private static double[] fromMiddle(double[] place) {
        return new double[] {place[0] - MIDDLE, place[1] - MIDDLE, place[2] - MIDDLE};
    }

    private static double[] about(double[] offset) {
        return new double[] {offset[0] + MIDDLE, offset[1] + MIDDLE, offset[2] + MIDDLE};
    }

    /**
     * A direction written for a block facing north, turned to the facing or axis a state's property names: a block
     * along z lies as one facing north, along x as one facing east and along y as one facing up. Any other value turns
     * nothing.
     */
    static double[] turn(double[] way, String towards) {
        double x = way[0];
        double y = way[1];
        double z = way[2];
        return switch (towards == null ? "north" : towards) {
            case "south" -> new double[] {-x, y, -z};
            case "east", "x" -> new double[] {-z, y, x};
            case "west" -> new double[] {z, y, -x};
            case "up", "y" -> new double[] {x, -z, y};
            case "down" -> new double[] {x, z, -y};
            default -> way;
        };
    }
}
