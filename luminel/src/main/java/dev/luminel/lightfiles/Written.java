package dev.luminel.lightfiles;

import dev.luminel.lightfiles.LinedJson.Node;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The values a light file writes, as every kind of light in it reads them: a colour, a number, a flag, a place. */
final class Written {
    private static final Pattern HEX = Pattern.compile("#?[0-9a-fA-F]{6}");
    private static final int CHANNEL_MAX = 255;

    private Written() {
    }

    /** A light that cannot be read, with the line of what is wrong. */
    static final class Unreadable extends Exception {
        private static final long serialVersionUID = 1L;
        final int line;

        Unreadable(Node at, String message) {
            super(message);
            line = at.line();
        }
    }

    /** A light's members, each key not among {@code known} told to {@code problems} and passed over. */
    static Map<String, Node> members(Node written, Set<String> known, LightFile.Problems problems) throws Unreadable {
        Map<String, Node> said = written.members();
        if (said == null) {
            throw new Unreadable(written, "a light must be an object");
        }
        for (Map.Entry<String, Node> member : said.entrySet()) {
            if (!known.contains(member.getKey())) {
                problems.at(member.getValue().line(), "\"" + member.getKey() + "\" is not known and is passed over");
            }
        }
        return said;
    }

    /** A light's colour, as Bedrock writes one: "#RRGGBB" or three numbers from 0 to 255. */
    static int colour(Node light, Map<String, Node> said) throws Unreadable {
        Node colour = said.get("light_color");
        if (colour == null) {
            throw new Unreadable(light, "a light needs a \"light_color\"");
        }
        if (colour.value() instanceof String hex && HEX.matcher(hex).matches()) {
            return Integer.parseInt(hex.substring(hex.length() - 6), 16);
        }
        if (colour.values() == null) {
            throw new Unreadable(colour, "\"light_color\" is \"#RRGGBB\" or [red, green, blue], each from 0 to 255");
        }
        int packed = 0;
        for (double channel : numbers(colour, "light_color")) {
            if (channel < 0 || channel > CHANNEL_MAX) {
                throw new Unreadable(colour,
                    "\"light_color\" is \"#RRGGBB\" or [red, green, blue], each from 0 to 255");
            }
            packed = packed << 8 | (int) Math.round(channel);
        }
        return packed;
    }

    /** A number above 0 and at most {@code most}, or {@code otherwise} where none is given. */
    static double number(Node said, String key, double otherwise, double most) throws Unreadable {
        if (said == null) {
            return otherwise;
        }
        if (said.value() instanceof Double number && number > 0 && number <= most) {
            return number;
        }
        throw new Unreadable(said, "\"" + key + "\" is a number above 0, at most " + most);
    }

    /** True or false, or {@code otherwise} where neither is given. */
    static boolean flag(Node said, String key, boolean otherwise) throws Unreadable {
        if (said == null) {
            return otherwise;
        }
        if (said.value() instanceof Boolean flag) {
            return flag;
        }
        throw new Unreadable(said, "\"" + key + "\" is true or false");
    }

    /** Three numbers, [x, y, z]. */
    static double[] numbers(Node said, String key) throws Unreadable {
        List<Node> values = said.values();
        if (values == null || values.size() != 3 || !values.stream().allMatch(node -> node.value() instanceof Double)) {
            throw new Unreadable(said, "\"" + key + "\" is three numbers, [x, y, z]");
        }
        return values.stream().mapToDouble(node -> (Double) node.value()).toArray();
    }
}
