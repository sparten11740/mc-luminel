package dev.luminel.lightfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.Light;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A pack's file of block lights as read: an entry as Bedrock writes one, a light's reach from its state's light level
 * or as written, the states a light holds for, a light turned with its block's facing, a segment, and each mistake
 * told of with its line at the cost of that light alone.
 */
class LightFileTest {
    private static final double NEAR = 1e-9;

    @Test
    void anEntryAsBedrockWritesItIsAPointInTheBlocksMiddleReachingAsFarAsItsLightLevel() {
        Light light = TestBlockLights.light("{\"light_color\": \"#EFE39D\", \"light_type\": \"point_light\"}",
            Map.of(), 14).in(10, 64, -3);
        PointLight point = (PointLight) light;
        assertEquals(0xEFE39D, point.color());
        assertEquals(14F, point.reach());
        assertEquals(1F, point.intensity());
        assertTrue(point.standsIn());
        assertEquals(List.of(10.5, 64.5, -2.5), List.of(point.x(), point.y(), point.z()));
        assertEquals(List.of(), TestBlockLights.PROBLEMS);
    }

    @Test
    void aColorMayBeThreeNumbers() {
        assertEquals(0xFF8000, TestBlockLights.light("{\"light_color\": [255, 128, 0]}", Map.of(), 5).in(0, 0, 0)
            .color());
    }

    @Test
    void aStateGivingOffNoLightHasNoneUnlessItsReachIsWritten() {
        assertNull(TestBlockLights.light("{\"light_color\": \"#FFFFFF\"}", Map.of(), 0));
        Light written = TestBlockLights.light("{\"light_color\": \"#FFFFFF\", \"reach\": 6.5, \"intensity\": 0.5,"
            + " \"stand_in\": false}", Map.of(), 0).in(0, 0, 0);
        assertEquals(6.5F, written.reach());
        assertEquals(0.5F, written.intensity());
        assertFalse(written.standsIn());
    }

    @Test
    void aStateTakesTheFirstLightThatHoldsForIt() {
        String lights = "[{\"when\": {\"lit\": true, \"candles\": [3, 4]}, \"light_color\": \"#FF0000\"},"
            + " {\"when\": {\"lit\": \"true\"}, \"light_color\": \"#00FF00\"}]";
        assertEquals(0xFF0000, TestBlockLights.light(lights, Map.of("lit", "true", "candles", "4"), 12).in(0, 0, 0)
            .color());
        assertEquals(0x00FF00, TestBlockLights.light(lights, Map.of("lit", "true", "candles", "1"), 3).in(0, 0, 0)
            .color());
        assertNull(TestBlockLights.light(lights, Map.of("lit", "false", "candles", "4"), 12));
        assertNull(TestBlockLights.light(lights, Map.of(), 12));
    }

    @Test
    void aLightWrittenForABlockFacingNorthTurnsWithItsFacing() {
        String torch = "{\"light_color\": \"#FFB866\", \"at\": [0.5, 0.92, 0.77], \"facing\": [0, 0, -1],"
            + " \"rotate_by\": \"facing\"}";
        assertPlace(0.5, 0.92, 0.77, 0, 0, -1, TestBlockLights.light(torch, Map.of("facing", "north"), 14));
        assertPlace(0.5, 0.92, 0.23, 0, 0, 1, TestBlockLights.light(torch, Map.of("facing", "south"), 14));
        assertPlace(0.23, 0.92, 0.5, 1, 0, 0, TestBlockLights.light(torch, Map.of("facing", "east"), 14));
        assertPlace(0.77, 0.92, 0.5, -1, 0, 0, TestBlockLights.light(torch, Map.of("facing", "west"), 14));
        assertPlace(0.5, 0.23, 0.92, 0, 1, 0, TestBlockLights.light(torch, Map.of("facing", "up"), 14));
        assertPlace(0.5, 0.77, 0.08, 0, -1, 0, TestBlockLights.light(torch, Map.of("facing", "down"), 14));
    }

    @Test
    void aLightWithTwoEndsIsASegmentAlongItsBlocksAxis() {
        String rod = "{\"light_color\": \"#FFFFFF\", \"at\": [0.5, 0.5, 0.1], \"to\": [0.5, 0.5, 0.9],"
            + " \"rotate_by\": \"axis\"}";
        SegmentLight upright = (SegmentLight) TestBlockLights.light(rod, Map.of("axis", "y"), 14).in(0, 0, 0);
        assertEquals(0.9, upright.y1(), NEAR);
        assertEquals(0.1, upright.y2(), NEAR);
        assertEquals(0.5, upright.z1(), NEAR);
        SegmentLight along = (SegmentLight) TestBlockLights.light(rod, Map.of("axis", "x"), 14).in(4, 0, 0);
        assertEquals(4.9, along.x1(), NEAR);
        assertEquals(4.1, along.x2(), NEAR);
    }

    @Test
    void anIdWithoutANamespaceIsTheGamesOwnAndATagKeepsItsMark() {
        LightFile file = TestBlockLights.read("{\"format_version\": 1, \"priority\": 3, \"luminel:block_lights\":"
            + " {\"torch\": {\"light_color\": \"#FFFFFF\"}, \"#candles\": {\"light_color\": \"#FFFFFF\"},"
            + " \"mymod:lamp\": []}}");
        assertEquals(List.of("minecraft:torch", "#minecraft:candles", "mymod:lamp"), List.copyOf(file.blocks.keySet()));
        assertEquals(3, file.priority);
        assertTrue(file.blocks.get("mymod:lamp").isEmpty());
    }

    @Test
    void aMistakeIsToldOfWithItsLineAndCostsOnlyItsLight() {
        LightFile file = TestBlockLights.read("""
            {
              "format_version": 1,
              "luminel:block_lights": {
                "minecraft:torch": { "light_color": "#FFB866", "glow": 3 },
                "minecraft:lantern": {
                  "light_color": "orange"
                },
                "minecraft:glowstone": [
                  { "light_color": "#FFD27A", "reach": 40 },
                  { "light_color": "#FFD27A" }
                ],
                "Not A Block": { "light_color": "#FFFFFF" }
              }
            }
            """);
        assertEquals(List.of("minecraft:torch", "minecraft:glowstone"), List.copyOf(file.blocks.keySet()));
        assertEquals(1, file.blocks.get("minecraft:glowstone").size());
        assertEquals(4, TestBlockLights.PROBLEMS.size());
        assertTrue(TestBlockLights.PROBLEMS.get(0).startsWith("4: \"glow\" is not known"));
        assertTrue(TestBlockLights.PROBLEMS.get(1).startsWith("6: minecraft:lantern: \"light_color\""));
        assertTrue(TestBlockLights.PROBLEMS.get(2).startsWith("9: minecraft:glowstone: \"reach\""));
        assertTrue(TestBlockLights.PROBLEMS.get(3).startsWith("12: \"Not A Block\" is no block id"));
    }

    @Test
    void aKeyWrittenAsNullIsAMistakeThatCostsOnlyItsLight() {
        for (String key : List.of("light_color", "light_type", "when", "intensity", "reach", "at", "to", "facing",
            "rotate_by", "stand_in")) {
            String lantern = key.equals("light_color") ? "{\"light_color\": null}"
                : "{\"light_color\": \"#FFFFFF\", \"" + key + "\": null}";
            LightFile file = TestBlockLights.read("{\"format_version\": 1, \"luminel:block_lights\": {"
                + "\"minecraft:torch\": {\"light_color\": \"#FFB866\"}, \"minecraft:lantern\": " + lantern + "}}");
            assertNotNull(file.blocks.get("minecraft:torch"), key);
            assertNull(file.blocks.get("minecraft:lantern"), key);
            assertEquals(1, TestBlockLights.PROBLEMS.size(), key + ": " + TestBlockLights.PROBLEMS);
        }
    }

    @Test
    void aFileThatIsNotJsonOrOfAnotherFormatIsPassedOverWithItsLine() {
        assertNull(TestBlockLights.read("{\n  \"format_version\": 1,\n  \"luminel:block_lights\": {\n    oops\n}"));
        assertTrue(TestBlockLights.PROBLEMS.get(0).startsWith("4: not JSON"), TestBlockLights.PROBLEMS.toString());
        assertNull(TestBlockLights.read("{\n  \"format_version\": 2,\n  \"luminel:block_lights\": {}\n}"));
        assertTrue(TestBlockLights.PROBLEMS.get(0).startsWith("2: \"format_version\" must be 1"));
        assertNotNull(TestBlockLights.read("{\"format_version\": 1, \"luminel:block_lights\": {}}"));
    }

    @Test
    void aFileNestedTooDeepIsPassedOverAndAKeyWrittenTwiceIsToldOf() {
        String deep = "[".repeat(10_000) + "]".repeat(10_000);
        assertNull(TestBlockLights.read("{\"format_version\": 1, \"luminel:block_lights\": " + deep + "}"));
        assertTrue(TestBlockLights.PROBLEMS.get(0).contains("nest more than"), TestBlockLights.PROBLEMS.toString());
        LightFile twice = TestBlockLights.read("""
            {
              "format_version": 1,
              "luminel:block_lights": {
                "minecraft:torch": { "light_color": "#FF0000" },
                "minecraft:torch": { "light_color": "#00FF00" }
              }
            }
            """);
        assertEquals(List.of("5: \"minecraft:torch\" is written twice in one object; the last is read"),
            TestBlockLights.PROBLEMS);
        assertEquals(0x00FF00, twice.blocks.get("minecraft:torch").get(0).color());
    }

    private static void assertPlace(double x, double y, double z, double facingX, double facingY, double facingZ,
        StateLight light) {
        PointLight point = (PointLight) light.in(0, 0, 0);
        assertEquals(x, point.x(), NEAR);
        assertEquals(y, point.y(), NEAR);
        assertEquals(z, point.z(), NEAR);
        assertEquals(facingX, point.facingX(), NEAR);
        assertEquals(facingY, point.facingY(), NEAR);
        assertEquals(facingZ, point.facingZ(), NEAR);
    }
}
