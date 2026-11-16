package dev.luminel.lightfiles;

import dev.luminel.lightfiles.EntityLightRule.Kind;
import dev.luminel.lightfiles.LinedJson.Node;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One of LambDynamicLights' files, {@code assets/<namespace>/dynamiclights/item/*.json} or {@code entity/*.json}, read
 * as far as Luminel has the same thing (docs/light-files.md): a {@code match} naming only ids or a tag, a {@code
 * luminance} that is a number, the item's own block's, or one of LambDynamicLights' two that change in water, and
 * {@code water_sensitive}. Anything else, a predicate on components or a luminance worked out in LambDynamicLights'
 * code, has the file passed over.
 */
final class DynamicLightsFile {
    private static final Set<String> KEYS = Set.of("match", "luminance", "water_sensitive", "silence_error");
    private static final String NAMESPACE = "lambdynlights:";
    private static final int BRIGHTEST = 15;
    private static final int IN_WATER = EntityLightRule.bit("in_water");
    /** What {@link #level} gives for a luminance it cannot read. */
    private static final float UNREADABLE = -1;

    private DynamicLightsFile() {
    }

    /**
     * Reads a file listing things of that kind and adds what it lists to {@code into}, each lit as {@code lit} says at
     * the reach of its luminance, unless something listed it already; whether the file was read.
     */
    static boolean read(Reader in, Kind kind, EntityLightRule lit, Map<String, List<EntityLightRule>> into) {
        Map<String, Node> top;
        try {
            top = LinedJson.read(in, (line, problem) -> { }).members();
        } catch (LinedJson.Malformed malformed) {
            return false;
        }
        if (top == null || !KEYS.containsAll(top.keySet())) {
            return false;
        }
        List<String> keys = matched(top.get("match"), kind.dynamicLightsMatch);
        List<EntityLightRule> rules = rules(top.get("luminance"), lit, kind);
        if (keys == null || rules == null) {
            return false;
        }
        if (top.containsKey("water_sensitive") && Boolean.TRUE.equals(top.get("water_sensitive").value())) {
            rules = rules.stream().map(rule -> rule.with(rule.reach(), IN_WATER, 0)).toList();
        }
        for (String key : keys) {
            into.putIfAbsent(key, rules);
        }
        return true;
    }

    /** The ids or the tag a match names under {@code key}, namespaced; null where it asks for anything more. */
    private static List<String> matched(Node match, String key) {
        Map<String, Node> said = match == null ? null : match.members();
        if (said == null || said.size() != 1 || !said.containsKey(key)) {
            return null;
        }
        Node named = said.get(key);
        List<Node> each = named.values() == null ? List.of(named) : named.values();
        List<String> keys = new ArrayList<>();
        for (Node one : each) {
            if (!(one.value() instanceof String id) || id.isEmpty()) {
                return null;
            }
            keys.add(LightFile.namespaced(id));
        }
        return keys;
    }

    /** The lights a luminance gives, the first that holds being the light, or null for one Luminel has nothing like. */
    private static List<EntityLightRule> rules(Node luminance, EntityLightRule lit, Kind kind) {
        if (luminance == null) {
            return null;
        }
        if (luminance.value() instanceof Double) {
            return dryAndWet(luminance, luminance, lit);
        }
        Map<String, Node> said = luminance.members();
        Object type = said == null || said.get("type") == null ? null : said.get("type").value();
        if (!(type instanceof String named)) {
            return null;
        }
        return switch (named.startsWith(NAMESPACE) ? named.substring(NAMESPACE.length()) : named) {
            case "block_self" -> kind.ownBlock ? List.of(lit.with(0, 0, 0)) : null;
            case "water_sensitive" -> dryAndWet(said.get("out_of_water"), said.get("in_water"), lit);
            case "wet_sensitive" -> dryAndWet(said.get("dry"), said.get("wet"), lit);
            default -> null;
        };
    }

    /**
     * The lights of a luminance out of water and under it, each from 0 to 15, 0 where not written: one light where
     * both are the same; null where either cannot be read or both are 0.
     */
    private static List<EntityLightRule> dryAndWet(Node dry, Node wet, EntityLightRule lit) {
        float out = level(dry);
        float in = level(wet);
        if (out == UNREADABLE || in == UNREADABLE || out + in == 0) {
            return null;
        }
        if (out == in) {
            return List.of(lit.with(out, 0, 0));
        }
        List<EntityLightRule> rules = new ArrayList<>();
        if (out > 0) {
            rules.add(lit.with(out, IN_WATER, 0));
        }
        if (in > 0) {
            rules.add(lit.with(in, IN_WATER, IN_WATER));
        }
        return rules;
    }

    /** A luminance written as a number from 0 to 15, 0 where none is written, {@link #UNREADABLE} otherwise. */
    private static float level(Node said) {
        if (said == null) {
            return 0;
        }
        return said.value() instanceof Double level && level >= 0 && level <= BRIGHTEST ? level.floatValue()
            : UNREADABLE;
    }
}
