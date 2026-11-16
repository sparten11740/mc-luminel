package dev.luminel.lightfiles;

import dev.luminel.lightfiles.LinedJson.Node;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One of LambDynamicLights' files, {@code assets/<namespace>/dynamiclights/item/*.json} or {@code entity/*.json}, read
 * as far as Luminel has the same thing (docs/light-files.md): a {@code match} naming only ids or a tag, a {@code
 * luminance} that is a number, the item's own block's, or one of LambDynamicLights' two that water puts out, and
 * {@code water_sensitive}. Anything else, a predicate on components or a luminance worked out in LambDynamicLights'
 * code, has the file passed over.
 */
final class DynamicLightsFile {
    static final String ITEM_FOLDER = "dynamiclights/item";
    static final String ENTITY_FOLDER = "dynamiclights/entity";
    private static final Set<String> ITEM_KEYS = Set.of("match", "luminance", "water_sensitive", "silence_error");
    private static final String NAMESPACE = "lambdynlights:";
    private static final int BRIGHTEST = 15;
    private static final int IN_WATER = EntityLightRule.bit("in_water");

    private DynamicLightsFile() {
    }

    /**
     * Reads a file for items or for entities and adds what it lists to {@code into}, each lit as {@code lit} says at
     * the reach of its luminance, unless something listed it already; whether the file was read.
     */
    static boolean read(Reader in, boolean items, EntityLightRule lit, Map<String, List<EntityLightRule>> into) {
        Map<String, Node> top;
        try {
            top = LinedJson.read(in).members();
        } catch (LinedJson.Malformed malformed) {
            return false;
        }
        if (top == null || !ITEM_KEYS.containsAll(top.keySet())) {
            return false;
        }
        List<String> keys = matched(top.get("match"), items ? "items" : "type");
        EntityLightRule rule = rule(top.get("luminance"), lit, items);
        if (keys == null || rule == null) {
            return false;
        }
        if (top.containsKey("water_sensitive") && Boolean.TRUE.equals(top.get("water_sensitive").value())) {
            rule = rule.with(rule.reach(), IN_WATER, 0);
        }
        for (String key : keys) {
            into.putIfAbsent(key, List.of(rule));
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
            keys.add(id.contains(":") ? id : id.startsWith(LightFile.TAG) ? "#minecraft:" + id.substring(1)
                : "minecraft:" + id);
        }
        return keys;
    }

    /** The light a luminance gives, or null for one Luminel has nothing like. */
    private static EntityLightRule rule(Node luminance, EntityLightRule lit, boolean items) {
        if (luminance == null) {
            return null;
        }
        if (luminance.value() instanceof Double level) {
            return ofLevel(level, lit, 0);
        }
        Map<String, Node> said = luminance.members();
        Object type = said == null || said.get("type") == null ? null : said.get("type").value();
        if (!(type instanceof String named)) {
            return null;
        }
        String kind = named.startsWith(NAMESPACE) ? named.substring(NAMESPACE.length()) : named;
        if (items) {
            return kind.equals("block_self") ? lit.with(0, 0, 0) : null;
        }
        return switch (kind) {
            case "water_sensitive" -> ofLevel(value(said.get("out_of_water")), lit, IN_WATER);
            case "wet_sensitive" -> ofLevel(value(said.get("dry")), lit, 0);
            default -> null;
        };
    }

    private static Double value(Node said) {
        return said != null && said.value() instanceof Double number ? number : null;
    }

    /** The light of a luminance from 1 to 15, asking for those conditions to be false. */
    private static EntityLightRule ofLevel(Double level, EntityLightRule lit, int notSo) {
        if (level == null || level < 1 || level > BRIGHTEST) {
            return null;
        }
        return lit.with(level.floatValue(), notSo, 0);
    }
}
