package dev.luminel.blocks;

import dev.luminel.api.Light;
import dev.luminel.blocks.LinedJson.Node;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A pack's file of block lights as read (docs/block-lights.md): for each block id or tag it names, the lights its
 * states may take, the first that holds for a state being that state's, and none for an empty list. A mistake is told
 * to {@link Problems} with its line and costs only the light it is in; a file that is not JSON, or of a format this
 * Luminel does not read, is passed over whole.
 */
public final class BlockLightFile {
    /** The format this Luminel reads. */
    public static final int FORMAT = 1;
    static final String FORMAT_KEY = "format_version";
    static final String PRIORITY_KEY = "priority";
    static final String LIGHTS_KEY = "luminel:block_lights";
    /** What marks a key as a block tag. */
    static final String TAG = "#";
    private static final String DEFAULT_NAMESPACE = "minecraft:";
    private static final Pattern ID = Pattern.compile("#?([a-z0-9_.-]+:)?[a-z0-9_./-]+");
    private static final Pattern HEX = Pattern.compile("#?[0-9a-fA-F]{6}");
    /** Bedrock's light types, both read as Luminel's one. */
    private static final Set<String> LIGHT_TYPES = Set.of("point_light", "static_light");
    private static final Set<String> RULE_KEYS = Set.of("light_color", "light_type", "when", "intensity", "reach", "at",
        "to", "facing", "rotate_by", "stand_in");
    /** How far outside its block, in blocks, a light may lie. */
    private static final double OUTSIDE = 1;
    private static final double[] MIDDLE = {0.5, 0.5, 0.5};
    private static final int CHANNEL_MAX = 255;

    /** Told of each mistake in a file, with the line it is on, 0 where none is known. */
    @FunctionalInterface
    public interface Problems {
        void at(int line, String problem);
    }

    /** A rule that cannot be read, with the line of what is wrong. */
    private static final class Unreadable extends Exception {
        private static final long serialVersionUID = 1L;
        final int line;

        Unreadable(Node at, String message) {
            super(message);
            line = at.line();
        }
    }

    /** Files of a higher priority are asked first; 0 unless the file says. */
    final int priority;
    /** The lights by the block id or tag ("#" before it) they are for, namespaced, in the order written. */
    final Map<String, List<BlockLightRule>> lights;

    private BlockLightFile(int priority, Map<String, List<BlockLightRule>> lights) {
        this.priority = priority;
        this.lights = lights;
    }

    /** Reads a file, telling {@code problems} of its mistakes; null where it is passed over whole. */
    public static BlockLightFile read(Reader in, Problems problems) {
        Node root;
        try {
            root = LinedJson.read(in);
        } catch (LinedJson.Malformed malformed) {
            problems.at(malformed.line, malformed.getMessage());
            return null;
        }
        Map<String, Node> top = root.members();
        if (top == null || !isFormat(top.get(FORMAT_KEY))) {
            Node said = top == null ? root : top.getOrDefault(FORMAT_KEY, root);
            problems.at(said.line(), "\"" + FORMAT_KEY + "\" must be " + FORMAT + ", the format this Luminel reads;"
                + " the file is passed over");
            return null;
        }
        return new BlockLightFile(priority(top.get(PRIORITY_KEY), problems), lights(top, problems));
    }

    private static boolean isFormat(Node said) {
        return said != null && said.value() instanceof Double version && version == FORMAT;
    }

    private static int priority(Node said, Problems problems) {
        if (said == null) {
            return 0;
        }
        if (said.value() instanceof Double number && number == Math.rint(number)) {
            return number.intValue();
        }
        problems.at(said.line(), "\"" + PRIORITY_KEY + "\" must be a whole number; taken as 0");
        return 0;
    }

    private static Map<String, List<BlockLightRule>> lights(Map<String, Node> top, Problems problems) {
        Map<String, List<BlockLightRule>> lights = new LinkedHashMap<>();
        for (Map.Entry<String, Node> member : top.entrySet()) {
            if (!Set.of(FORMAT_KEY, PRIORITY_KEY, LIGHTS_KEY).contains(member.getKey())) {
                problems.at(member.getValue().line(), "\"" + member.getKey() + "\" is not known and is passed over");
            }
        }
        Node listed = top.get(LIGHTS_KEY);
        if (listed == null || listed.members() == null) {
            problems.at(listed == null ? 0 : listed.line(), "\"" + LIGHTS_KEY + "\" must be an object of block ids");
            return lights;
        }
        listed.members().forEach((key, value) -> addBlock(lights, key, value, problems));
        return lights;
    }

    private static void addBlock(Map<String, List<BlockLightRule>> lights, String key, Node value, Problems problems) {
        if (!ID.matcher(key).matches()) {
            problems.at(value.line(), "\"" + key + "\" is no block id or #tag");
            return;
        }
        List<Node> written = value.values() == null ? List.of(value) : value.values();
        List<BlockLightRule> rules = new ArrayList<>();
        for (Node rule : written) {
            try {
                rules.add(rule(rule, problems));
            } catch (Unreadable unreadable) {
                problems.at(unreadable.line, key + ": " + unreadable.getMessage() + "; this light is passed over");
            }
        }
        if (!rules.isEmpty() || written.isEmpty()) {
            lights.put(namespaced(key), rules);
        }
    }

    /** A block id or tag with its namespace, the game's own where the key gives none. */
    private static String namespaced(String key) {
        if (key.contains(":")) {
            return key;
        }
        return key.startsWith(TAG) ? TAG + DEFAULT_NAMESPACE + key.substring(1) : DEFAULT_NAMESPACE + key;
    }

    private static BlockLightRule rule(Node written, Problems problems) throws Unreadable {
        Map<String, Node> said = written.members();
        if (said == null) {
            throw new Unreadable(written, "a light must be an object");
        }
        for (Map.Entry<String, Node> member : said.entrySet()) {
            if (!RULE_KEYS.contains(member.getKey())) {
                problems.at(member.getValue().line(), "\"" + member.getKey() + "\" is not known and is passed over");
            }
        }
        if (!said.containsKey("light_color")) {
            throw new Unreadable(written, "a light needs a \"light_color\"");
        }
        Node type = said.get("light_type");
        if (type != null && !LIGHT_TYPES.contains(type.value())) {
            throw new Unreadable(type, "\"light_type\" is point_light or static_light");
        }
        double[] at = said.containsKey("at") ? place(said.get("at"), "at") : MIDDLE;
        double[] to = said.containsKey("to") ? place(said.get("to"), "to") : null;
        Node property = said.get("rotate_by");
        if (property != null && !(property.value() instanceof String)) {
            throw new Unreadable(property, "\"rotate_by\" names a block-state property");
        }
        return new BlockLightRule(when(said.get("when")), colour(said.get("light_color")),
            (float) number(said.get("intensity"), "intensity", 1, 1), (float) number(said.get("reach"), "reach", 0,
                Light.MAX_REACH), at, to, facing(said.get("facing")),
            property == null ? null : (String) property.value(), flag(said.get("stand_in")));
    }

    /** A colour as Bedrock writes one: "#RRGGBB" or three numbers from 0 to 255. */
    private static int colour(Node said) throws Unreadable {
        if (said.value() instanceof String hex && HEX.matcher(hex).matches()) {
            return Integer.parseInt(hex.substring(hex.length() - 6), 16);
        }
        if (said.values() == null) {
            throw new Unreadable(said, "\"light_color\" is \"#RRGGBB\" or [red, green, blue], each from 0 to 255");
        }
        double[] channels = numbers(said, "light_color");
        int colour = 0;
        for (double channel : channels) {
            if (channel < 0 || channel > CHANNEL_MAX) {
                throw new Unreadable(said, "\"light_color\" is \"#RRGGBB\" or [red, green, blue], each from 0 to 255");
            }
            colour = colour << 8 | (int) Math.round(channel);
        }
        return colour;
    }

    /** A number above 0 and at most {@code most}, or {@code otherwise} where none is given. */
    private static double number(Node said, String key, double otherwise, double most) throws Unreadable {
        if (said == null) {
            return otherwise;
        }
        if (said.value() instanceof Double number && number > 0 && number <= most) {
            return number;
        }
        throw new Unreadable(said, "\"" + key + "\" is a number above 0, at most " + most);
    }

    private static boolean flag(Node said) throws Unreadable {
        if (said == null || said.value() instanceof Boolean) {
            return said == null || (Boolean) said.value();
        }
        throw new Unreadable(said, "\"stand_in\" is true or false");
    }

    private static double[] place(Node said, String key) throws Unreadable {
        double[] place = numbers(said, key);
        for (double coordinate : place) {
            if (coordinate < -OUTSIDE || coordinate > 1 + OUTSIDE) {
                throw new Unreadable(said, "\"" + key + "\" lies within a block of its own block, from -1 to 2");
            }
        }
        return place;
    }

    private static double[] facing(Node said) throws Unreadable {
        if (said == null) {
            return null;
        }
        double[] way = numbers(said, "facing");
        if (way[0] == 0 && way[1] == 0 && way[2] == 0) {
            throw new Unreadable(said, "\"facing\" is a direction, not [0, 0, 0]");
        }
        return way;
    }

    private static double[] numbers(Node said, String key) throws Unreadable {
        List<Node> values = said.values();
        if (values == null || values.size() != 3 || !values.stream().allMatch(node -> node.value() instanceof Double)) {
            throw new Unreadable(said, "\"" + key + "\" is three numbers, [x, y, z]");
        }
        return values.stream().mapToDouble(node -> (Double) node.value()).toArray();
    }

    /** The property values a light asks for: each property's one value or several, as the game names them. */
    private static Map<String, Set<String>> when(Node said) throws Unreadable {
        if (said == null) {
            return Map.of();
        }
        if (said.members() == null) {
            throw new Unreadable(said, "\"when\" is an object of block-state properties");
        }
        Map<String, Set<String>> when = new HashMap<>();
        for (Map.Entry<String, Node> property : said.members().entrySet()) {
            Node value = property.getValue();
            List<Node> values = value.values() == null ? List.of(value) : value.values();
            Set<String> named = new HashSet<>();
            for (Node one : values) {
                named.add(valueName(one));
            }
            when.put(property.getKey(), named);
        }
        return when;
    }

    /** A property's value as the game names it: true, 3, north. */
    private static String valueName(Node said) throws Unreadable {
        if (said.value() instanceof Double number && number == Math.rint(number)) {
            return String.valueOf(number.longValue());
        }
        if (said.value() instanceof String || said.value() instanceof Boolean) {
            return said.value().toString();
        }
        throw new Unreadable(said, "a property's value in \"when\" is a word, a whole number, true or false");
    }
}
