package dev.luminel.lightfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.PointLight;
import dev.luminel.lightfiles.EntityLightRule.Kind;
import java.io.StringReader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The lights a pack's file gives items and entities, as read: an item's reach from its block's light level unless
 * written, an entity's always written, conditions on the entity, mistakes told of with their line; and
 * LambDynamicLights' files, read as far as Luminel has the same thing.
 */
class EntityLightFileTest {
    private static final int ON_FIRE = EntityLightRule.bit("on_fire");
    private static final int IN_WATER = EntityLightRule.bit("in_water");
    private static final EntityLightRule WARM = new EntityLightRule(0, 0, 0xFFC88A, 1F, 0F, null);

    @Test
    void anItemsLightReachesAsFarAsItsBlocksLightLevelUnlessTheFileSays() {
        EntityLightRule torch = item("{\"light_color\": \"#FFB866\"}");
        PointLight light = (PointLight) torch.light(14);
        assertEquals(14F, light.reach());
        assertEquals(0xFFB866, light.colour());
        assertNull(torch.light(0));
        assertEquals(8F, item("{\"light_color\": \"#FFB866\", \"reach\": 8, \"intensity\": 0.5}").light(0).reach());
    }

    @Test
    void aLightHoldsOnlyWhileItsConditionsAreAsWritten() {
        EntityLightRule dry = item("{\"when\": {\"in_water\": false}, \"light_color\": \"#FFB866\"}");
        assertTrue(dry.holds(0));
        assertTrue(dry.holds(ON_FIRE));
        assertFalse(dry.holds(IN_WATER));
        EntityLightRule burning = entity("*", "{\"when\": {\"on_fire\": true}, \"light_color\": \"#FF9838\","
            + " \"reach\": 12}");
        assertTrue(burning.holds(ON_FIRE | IN_WATER));
        assertFalse(burning.holds(IN_WATER));
    }

    @Test
    void anEntitysLightNeedsAReachAndMayLieOffItsFeet() {
        assertNull(TestBlockLights.section(Kind.ENTITY.key, "minecraft:blaze", "{\"light_color\": \"#FFA238\"}")
            .moving.get(Kind.ENTITY).get("minecraft:blaze"));
        assertTrue(TestBlockLights.PROBLEMS.get(0).contains("needs a \"reach\""), TestBlockLights.PROBLEMS.toString());
        EntityLightRule ghast = entity("minecraft:ghast", "{\"light_color\": \"#FFFFFF\", \"reach\": 6,"
            + " \"at\": [0, 2, 0]}");
        assertEquals(2.0, ghast.at()[1]);
    }

    @Test
    void aMistakeIsToldOfWithItsLineAndCostsOnlyItsLight() {
        LightFile file = TestBlockLights.read("""
            {
              "format_version": 1,
              "luminel:item_lights": {
                "torch": { "when": { "raining": true }, "light_color": "#FFB866" },
                "#mymod:lamps": { "light_color": "#FFB866", "at": [0, 1, 0] },
                "*": { "light_color": "#FFB866" }
              },
              "luminel:entity_lights": {
                "*": { "light_color": "#FF9838", "reach": 12 }
              },
              "luminel:particle_lights": {}
            }
            """);
        assertEquals(List.of("#mymod:lamps"), List.copyOf(file.moving.get(Kind.ITEM).keySet()));
        assertEquals(List.of("*"), List.copyOf(file.moving.get(Kind.ENTITY).keySet()));
        assertEquals(4, TestBlockLights.PROBLEMS.size(), TestBlockLights.PROBLEMS.toString());
        assertTrue(TestBlockLights.PROBLEMS.get(0).startsWith("11: \"luminel:particle_lights\" is not known"));
        assertTrue(TestBlockLights.PROBLEMS.get(1).startsWith("4: minecraft:torch: \"when\"")
            || TestBlockLights.PROBLEMS.get(1).startsWith("4: torch: \"when\""), TestBlockLights.PROBLEMS.toString());
        assertTrue(TestBlockLights.PROBLEMS.get(2).startsWith("5: \"at\" is not known"));
        assertTrue(TestBlockLights.PROBLEMS.get(3).startsWith("6: \"*\" is no item id"));
    }

    @Test
    void aFileWithNoSectionIsToldOfAndOneSayingHowLambDynamicLightsFilesAreLitIsKept() {
        LightFile empty = TestBlockLights.read("{\"format_version\": 1}");
        assertTrue(TestBlockLights.PROBLEMS.get(0).contains("lists no lights"));
        assertNull(empty.dynamicLights);
        LightFile reads = TestBlockLights.read("{\"format_version\": 1, \"luminel:dynamiclights\":"
            + " {\"light_color\": \"#FFC88A\"}}");
        assertTrue(TestBlockLights.PROBLEMS.isEmpty(), TestBlockLights.PROBLEMS.toString());
        assertEquals(0xFFC88A, reads.dynamicLights.colour());
    }

    @Test
    void lambDynamicLightsItemFilesGiveIdsAndTagsALightOfTheirLuminance() {
        Map<String, List<EntityLightRule>> items = new LinkedHashMap<>();
        assertTrue(dynamic("{\"match\": {\"items\": [\"minecraft:blaze_rod\", \"#mymod:glowing\"]},"
            + " \"luminance\": 10}", Kind.ITEM, items));
        assertTrue(dynamic("{\"match\": {\"items\": \"mymod:torch\"}, \"luminance\": {\"type\": \"block_self\"},"
            + " \"water_sensitive\": true}", Kind.ITEM, items));
        assertEquals(List.of("minecraft:blaze_rod", "#mymod:glowing", "mymod:torch"), List.copyOf(items.keySet()));
        EntityLightRule rod = items.get("minecraft:blaze_rod").get(0);
        assertEquals(10F, rod.light(0).reach());
        assertEquals(0xFFC88A, rod.light(0).colour());
        EntityLightRule torch = items.get("mymod:torch").get(0);
        assertEquals(14F, torch.light(14).reach());
        assertFalse(torch.holds(IN_WATER));
    }

    @Test
    void lambDynamicLightsEntityFilesAreReadWhereLevelsAreWrittenInWaterAndOutAndPassedOverOtherwise() {
        Map<String, List<EntityLightRule>> entities = new LinkedHashMap<>();
        assertTrue(dynamic("{\"match\": {\"type\": \"minecraft:blaze\"}, \"luminance\": {\"type\":"
            + " \"lambdynlights:wet_sensitive\", \"dry\": 10, \"wet\": 4}}", Kind.ENTITY, entities));
        assertTrue(dynamic("{\"match\": {\"type\": \"minecraft:fireball\"}, \"luminance\": {\"type\":"
            + " \"lambdynlights:water_sensitive\", \"out_of_water\": 14}}", Kind.ENTITY, entities));
        assertTrue(dynamic("{\"match\": {\"type\": \"minecraft:squid\"}, \"luminance\": {\"type\":"
            + " \"lambdynlights:water_sensitive\", \"in_water\": 6}}", Kind.ENTITY, entities));
        List<EntityLightRule> blaze = entities.get("minecraft:blaze");
        assertEquals(10F, blaze.get(0).light(0).reach());
        assertFalse(blaze.get(0).holds(IN_WATER));
        assertEquals(4F, blaze.get(1).light(0).reach());
        assertTrue(blaze.get(1).holds(IN_WATER));
        assertEquals(1, entities.get("minecraft:fireball").size());
        assertFalse(entities.get("minecraft:fireball").get(0).holds(IN_WATER));
        assertTrue(entities.get("minecraft:squid").get(0).holds(IN_WATER));
        assertFalse(entities.get("minecraft:squid").get(0).holds(0));
        assertFalse(dynamic("{\"match\": {\"type\": \"minecraft:creeper\"}, \"luminance\": {\"type\":"
            + " \"lambdynlights:creeper\"}}", Kind.ENTITY, entities));
        assertFalse(dynamic("{\"match\": {\"type\": \"minecraft:zombie\", \"flags\": {\"is_on_fire\": true}},"
            + " \"luminance\": 12}", Kind.ENTITY, entities));
        assertFalse(dynamic("{\"match\": {\"items\": \"a:b\", \"components\": {}}, \"luminance\": 12}", Kind.ITEM,
            entities));
        assertFalse(dynamic("not json", Kind.ITEM, entities));
        assertEquals(3, entities.size());
    }

    @Test
    void aLightFilesIdTagOrEveryEntityIsAskedBeforeLambDynamicLightsFiles() {
        LightFile file = TestBlockLights.read("{\"format_version\": 1,"
            + " \"luminel:item_lights\": {\"#minecraft:torches\": {\"light_color\": \"#FF0000\"}},"
            + " \"luminel:entity_lights\": {\"*\": {\"light_color\": \"#00FF00\", \"reach\": 12}}}");
        Map<String, List<EntityLightRule>> items = new LinkedHashMap<>();
        Map<String, List<EntityLightRule>> entities = new LinkedHashMap<>();
        dynamic("{\"match\": {\"items\": [\"minecraft:torch\", \"mymod:lamp\"]}, \"luminance\": 14}", Kind.ITEM,
            items);
        dynamic("{\"match\": {\"type\": \"minecraft:blaze\"}, \"luminance\": 10}", Kind.ENTITY, entities);
        EntityLightRules rules = new EntityLightRules(List.of(file), Map.of(Kind.ITEM, items, Kind.ENTITY, entities));
        assertEquals(0xFF0000, rules.rules(Kind.ITEM, "minecraft:torch", () -> Set.of("#minecraft:torches")).get(0)
            .colour());
        assertEquals(0xFFC88A, rules.rules(Kind.ITEM, "mymod:lamp", Set::of).get(0).colour());
        assertEquals(0x00FF00, rules.rules(Kind.ENTITY, "minecraft:blaze", Set::of).get(0).colour());
        assertEquals(3, rules.itemsListed());
    }

    @Test
    void whetherAnyPackListsALightIsAnsweredWithoutAllocatingAsItIsAskedEveryFrame() {
        LightFile file = TestBlockLights.read("{\"format_version\": 1,"
            + " \"luminel:entity_lights\": {\"minecraft:blaze\": {\"light_color\": \"#FF8000\", \"reach\": 10}}}");
        EntityLightRules listing = new EntityLightRules(List.of(file), Map.of());
        assertTrue(EntityLightRules.NONE.none(), "no pack, no light");
        assertFalse(listing.none(), "a pack listing a blaze");
        com.sun.management.ThreadMXBean threads =
            (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().threadId();
        boolean any = false;
        for (int frame = 0; frame < 1000; frame++) {
            any |= listing.none() || EntityLightRules.NONE.none();
        }
        long before = threads.getThreadAllocatedBytes(thread);
        for (int frame = 0; frame < 100_000; frame++) {
            any |= listing.none() || EntityLightRules.NONE.none();
        }
        long allocated = threads.getThreadAllocatedBytes(thread) - before;
        assertTrue(any && allocated < 10_000, "a hundred thousand frames' asking allocated " + allocated + " bytes");
    }

    @Test
    void whatAFileListedAlreadyKeepsItsLight() {
        Map<String, List<EntityLightRule>> items = new LinkedHashMap<>();
        items.put("minecraft:torch", List.of(item("{\"light_color\": \"#FF0000\"}")));
        dynamic("{\"match\": {\"items\": \"minecraft:torch\"}, \"luminance\": 14}", Kind.ITEM, items);
        assertEquals(0xFF0000, items.get("minecraft:torch").get(0).colour());
    }

    private static boolean dynamic(String json, Kind kind, Map<String, List<EntityLightRule>> into) {
        return DynamicLightsFile.read(new StringReader(json), kind, WARM, into);
    }

    private static EntityLightRule item(String written) {
        return TestBlockLights.section(Kind.ITEM.key, "minecraft:torch", written).moving.get(Kind.ITEM)
            .get("minecraft:torch").get(0);
    }

    private static EntityLightRule entity(String id, String written) {
        return TestBlockLights.section(Kind.ENTITY.key, id, written).moving.get(Kind.ENTITY).get(id).get(0);
    }
}
