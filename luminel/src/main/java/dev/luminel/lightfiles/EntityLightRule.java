package dev.luminel.lightfiles;

import dev.luminel.api.Light;
import dev.luminel.api.PointLight;
import dev.luminel.lightfiles.LinedJson.Node;
import dev.luminel.lightfiles.Written.Unreadable;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One light of a pack's file for an item or an entity (docs/light-files.md): what must be so of the entity, or of the
 * one holding the item, for the light to hold ({@code asked} the conditions named, {@code wanted} those that must be
 * true), its colour, intensity and reach (0 for the reach of the light level of the item's block), and where it lies
 * from the middle of the entity's feet, null for where Luminel puts it.
 */
record EntityLightRule(int asked, int wanted, int colour, float intensity, float reach, double[] at) {
    /** The conditions a light may ask for in {@code when}, each a bit of {@link #asked} in this order. */
    static final List<String> CONDITIONS = List.of("on_fire", "in_water", "glowing");
    private static final Set<String> ITEM_KEYS = Set.of("light_color", "when", "intensity", "reach");
    private static final Set<String> ENTITY_KEYS = Set.of("light_color", "when", "intensity", "reach", "at");
    private static final Set<String> DYNAMIC_LIGHTS_KEYS = Set.of("light_color", "intensity");
    /** How far from its entity's feet, in blocks, a light may lie along each axis. */
    private static final double FARTHEST = 16;

    /**
     * The sections of a light file that list things that move, each read alike: its key, what it lists (for the log),
     * whether {@code "*"} lists every one without an entry, whether a light without a reach takes the light level of
     * the item's own block (else it must give one), the keys a light may have, and LambDynamicLights' folder and
     * {@code match} key for the same things.
     */
    enum Kind {
        ITEM("luminel:item_lights", "item", false, true, ITEM_KEYS, "dynamiclights/item", "items"),
        ENTITY("luminel:entity_lights", "entity", true, false, ENTITY_KEYS, "dynamiclights/entity", "type");

        final String key;
        final String listed;
        final boolean every;
        final boolean ownBlock;
        private final Set<String> keys;
        final String dynamicLightsFolder;
        final String dynamicLightsMatch;

        Kind(String key, String listed, boolean every, boolean ownBlock, Set<String> keys, String dynamicLightsFolder,
            String dynamicLightsMatch) {
            this.key = key;
            this.listed = listed;
            this.every = every;
            this.ownBlock = ownBlock;
            this.keys = keys;
            this.dynamicLightsFolder = dynamicLightsFolder;
            this.dynamicLightsMatch = dynamicLightsMatch;
        }
    }

    /** Reads a light as written in a section of that kind. */
    static EntityLightRule read(Node written, LightFile.Problems problems, Kind kind) throws Unreadable {
        return read(written, problems, kind.keys, !kind.ownBlock);
    }

    /** Reads what LambDynamicLights' files are lit with: a colour, and an intensity if written. */
    static EntityLightRule readDynamicLights(Node written, LightFile.Problems problems) throws Unreadable {
        return read(written, problems, DYNAMIC_LIGHTS_KEYS, false);
    }

    /** Reads a light that may have those keys, and must give its reach if it {@code needsReach}. */
    private static EntityLightRule read(Node written, LightFile.Problems problems, Set<String> keys,
        boolean needsReach) throws Unreadable {
        Map<String, Node> said = Written.members(written, keys, problems);
        int colour = Written.colour(written, said);
        if (needsReach && !said.containsKey("reach")) {
            throw new Unreadable(written, "a light in this section needs a \"reach\"");
        }
        int[] when = when(said.get("when"));
        return new EntityLightRule(when[0], when[1], colour,
            (float) Written.number(said.get("intensity"), "intensity", 1, 1),
            (float) Written.number(said.get("reach"), "reach", 0, Light.MAX_REACH), at(said.get("at")));
    }

    /** The conditions asked for and those of them that must be true, a bit each. */
    private static int[] when(Node said) throws Unreadable {
        if (said == null) {
            return new int[2];
        }
        if (said.members() == null) {
            throw new Unreadable(said, "\"when\" is an object of conditions, each true or false: " + CONDITIONS);
        }
        int[] when = new int[2];
        for (Map.Entry<String, Node> condition : said.members().entrySet()) {
            int bit = bit(condition.getKey());
            if (bit == 0 || !(condition.getValue().value() instanceof Boolean must)) {
                throw new Unreadable(condition.getValue(), "\"when\" is an object of conditions, each true or false: "
                    + CONDITIONS);
            }
            when[0] |= bit;
            when[1] |= must ? bit : 0;
        }
        return when;
    }

    /** A condition's bit, or 0 for a name that is none. */
    static int bit(String condition) {
        int at = CONDITIONS.indexOf(condition);
        return at < 0 ? 0 : 1 << at;
    }

    private static double[] at(Node said) throws Unreadable {
        if (said == null) {
            return null;
        }
        double[] at = Written.numbers(said, "at");
        for (double coordinate : at) {
            if (Math.abs(coordinate) > FARTHEST) {
                throw new Unreadable(said, "\"at\" lies within " + FARTHEST + " blocks of the entity's feet");
            }
        }
        return at;
    }

    /** The same light with that reach and those conditions asked besides its own, as a file of another format gives. */
    EntityLightRule with(float reaches, int alsoAsked, int alsoWanted) {
        return new EntityLightRule(asked | alsoAsked, wanted | alsoWanted, colour, intensity, reaches, at);
    }

    /** Whether the light holds for an entity of which those conditions are so. */
    boolean holds(int conditions) {
        return (conditions & asked) == wanted;
    }

    /**
     * The light at its group's origin, with the reach of that light level where the rule gives none; null where that
     * leaves it no reach.
     */
    Light light(int level) {
        float reaches = reach > 0 ? reach : level;
        return reaches <= 0 ? null : PointLight.at(0, 0, 0).colour(colour).intensity(intensity).reach(reaches);
    }
}
