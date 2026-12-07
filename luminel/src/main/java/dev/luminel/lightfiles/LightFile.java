package dev.luminel.lightfiles;

import dev.luminel.api.Light;
import dev.luminel.lightfiles.EntityLightRule.Kind;
import dev.luminel.lightfiles.LinedJson.Node;
import dev.luminel.lightfiles.Written.Unreadable;
import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A pack's file of lights as read (docs/light-files.md): for each block, item and entity id or tag it names, the
 * lights it may take, the first that holds being its light, and none for an empty list. A mistake is told to {@link
 * Problems} with its line and costs only the light it is in; a file that is not JSON, or of a format this Luminel does
 * not read, is passed over whole.
 */
public final class LightFile {
    /** The format this Luminel reads. */
    public static final int FORMAT = 1;
    static final String FORMAT_KEY = "format_version";
    static final String PRIORITY_KEY = "priority";
    static final String BLOCKS_KEY = "luminel:block_lights";
    /** The key that has LambDynamicLights' files read too, lit as it says. */
    static final String DYNAMIC_LIGHTS_KEY = "luminel:dynamiclights";
    private static final List<String> SECTION_KEYS = sectionKeys();
    /** What marks a key as a tag, and the key for every entity. */
    static final String TAG = "#";
    static final String EVERY = "*";
    private static final String DEFAULT_NAMESPACE = "minecraft:";
    private static final Pattern ID = Pattern.compile("#?([a-z0-9_.-]+:)?[a-z0-9_./-]+");
    private static final Pattern ENTITY_ID = Pattern.compile(ID.pattern() + "|\\*");
    /** Bedrock's light types, both read as Luminel's one. */
    private static final Set<String> LIGHT_TYPES = Set.of("point_light", "static_light");
    private static final Set<String> RULE_KEYS = Set.of("light_color", "light_type", "when", "intensity", "reach", "at",
        "to", "facing", "rotate_by", "stand_in");
    /** How far outside its block, in blocks, a light may lie. */
    private static final double OUTSIDE = 1;
    private static final double[] MIDDLE = {0.5, 0.5, 0.5};

    /** Told of each mistake in a file, with the line it is on, 0 where none is known. */
    @FunctionalInterface
    public interface Problems {
        void at(int line, String problem);
    }

    /** Files of a higher priority are asked first; 0 unless the file says. */
    final int priority;
    /** The lights by the block id or tag ("#" before it) they are for, namespaced, in the order written. */
    final Map<String, List<BlockLightRule>> blocks;
    /** The lights of each kind of thing that moves likewise, keyed {@link #EVERY} too where the kind has that. */
    final Map<Kind, Map<String, List<EntityLightRule>>> moving = new EnumMap<>(Kind.class);
    /** What LambDynamicLights' files are lit with, or null where the file does not have them read. */
    final EntityLightRule dynamicLights;

    private LightFile(int priority, Map<String, Node> top, Problems problems) {
        this.priority = priority;
        blocks = section(top, BLOCKS_KEY, ID, "block", LightFile::rule, problems);
        for (Kind kind : Kind.values()) {
            moving.put(kind, section(top, kind.key, kind.every ? ENTITY_ID : ID, kind.listed,
                (written, told) -> EntityLightRule.read(written, told, kind), problems));
        }
        dynamicLights = dynamicLights(top.get(DYNAMIC_LIGHTS_KEY), problems);
    }

    /** Reads a file, telling {@code problems} of its mistakes; null where it is passed over whole. */
    public static LightFile read(Reader in, Problems problems) {
        Node root;
        try {
            root = LinedJson.read(in, problems);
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
        tellOfUnknownKeys(top, problems);
        return new LightFile(priority(top.get(PRIORITY_KEY), problems), top, problems);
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

    /** Reads one light of a section as written. */
    @FunctionalInterface
    private interface LightReader<R> {
        R read(Node written, Problems problems) throws Unreadable;
    }

    private static List<String> sectionKeys() {
        List<String> keys = new ArrayList<>(List.of(BLOCKS_KEY));
        for (Kind kind : Kind.values()) {
            keys.add(kind.key);
        }
        keys.add(DYNAMIC_LIGHTS_KEY);
        return List.copyOf(keys);
    }

    private static void tellOfUnknownKeys(Map<String, Node> top, Problems problems) {
        for (Map.Entry<String, Node> member : top.entrySet()) {
            String key = member.getKey();
            if (!SECTION_KEYS.contains(key) && !key.equals(FORMAT_KEY) && !key.equals(PRIORITY_KEY)) {
                problems.at(member.getValue().line(), "\"" + key + "\" is not known and is passed over");
            }
        }
        if (SECTION_KEYS.stream().noneMatch(top::containsKey)) {
            problems.at(0, "the file lists no lights: it has none of " + SECTION_KEYS);
        }
    }

    /**
     * A section's lights by the id or tag they are for, namespaced, in the order written; none where the file has no
     * such section. A key must match {@code ids}; {@code listed} says what the section lists, for the log.
     */
    private static <R> Map<String, List<R>> section(Map<String, Node> top, String key, Pattern ids, String listed,
        LightReader<R> reader, Problems problems) {
        Map<String, List<R>> lights = new LinkedHashMap<>();
        Node section = top.get(key);
        if (section == null) {
            return lights;
        }
        if (section.members() == null) {
            problems.at(section.line(), "\"" + key + "\" must be an object of " + listed + " ids");
            return lights;
        }
        for (Map.Entry<String, Node> member : section.members().entrySet()) {
            if (ids.matcher(member.getKey()).matches()) {
                add(lights, member.getKey(), member.getValue(), reader, problems);
            } else {
                problems.at(member.getValue().line(), "\"" + member.getKey() + "\" is no " + listed + " id or #tag");
            }
        }
        return lights;
    }

    private static <R> void add(Map<String, List<R>> lights, String key, Node value, LightReader<R> reader,
        Problems problems) {
        List<Node> written = value.values() == null ? List.of(value) : value.values();
        List<R> rules = new ArrayList<>();
        for (Node rule : written) {
            try {
                rules.add(reader.read(rule, problems));
            } catch (Unreadable unreadable) {
                problems.at(unreadable.line, key + ": " + unreadable.getMessage() + "; this light is passed over");
            }
        }
        if (!rules.isEmpty() || written.isEmpty()) {
            lights.put(namespaced(key), rules);
        }
    }

    /** An id or tag with its namespace, the game's own where the key gives none. */
    static String namespaced(String key) {
        if (key.contains(":") || key.equals(EVERY)) {
            return key;
        }
        return key.startsWith(TAG) ? TAG + DEFAULT_NAMESPACE + key.substring(1) : DEFAULT_NAMESPACE + key;
    }

    /** What LambDynamicLights' files are lit with, if the file says to read them. */
    private static EntityLightRule dynamicLights(Node said, Problems problems) {
        try {
            return said == null ? null : EntityLightRule.readDynamicLights(said, problems);
        } catch (Unreadable unreadable) {
            problems.at(unreadable.line, DYNAMIC_LIGHTS_KEY + ": " + unreadable.getMessage() + "; it is passed over");
            return null;
        }
    }

    private static BlockLightRule rule(Node written, Problems problems) throws Unreadable {
        Map<String, Node> said = Written.members(written, RULE_KEYS, problems);
        int color = Written.color(written, said);
        Node type = said.get("light_type");
        if (type != null && !(type.value() instanceof String named && LIGHT_TYPES.contains(named))) {
            throw new Unreadable(type, "\"light_type\" is point_light or static_light");
        }
        double[] at = said.containsKey("at") ? place(said.get("at"), "at") : MIDDLE;
        double[] to = said.containsKey("to") ? place(said.get("to"), "to") : null;
        Node property = said.get("rotate_by");
        if (property != null && !(property.value() instanceof String)) {
            throw new Unreadable(property, "\"rotate_by\" names a block-state property");
        }
        return new BlockLightRule(when(said.get("when")), color,
            (float) Written.number(said.get("intensity"), "intensity", 1, 1),
            (float) Written.number(said.get("reach"), "reach", 0, Light.MAX_REACH), at, to, facing(said.get("facing")),
            property == null ? null : (String) property.value(), Written.flag(said.get("stand_in"), "stand_in", true));
    }

    private static double[] place(Node said, String key) throws Unreadable {
        double[] place = Written.numbers(said, key);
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
        double[] way = Written.numbers(said, "facing");
        if (way[0] == 0 && way[1] == 0 && way[2] == 0) {
            throw new Unreadable(said, "\"facing\" is a direction, not [0, 0, 0]");
        }
        return way;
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
