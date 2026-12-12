package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lightfiles.StateLight;
import dev.luminel.lightfiles.TestBlockLights;
import dev.luminel.render.BlockLightSections;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The lights resource packs give blocks round the camera: each block found gets its light, blocks side by side one
 * between them, lost as the block, its chunk or its section's place in the window goes; past the most, the nearest
 * sections' blocks keep theirs; and a frame reads and places only within its budget.
 */
class BlockLightSectionsTest {
    private static final StateLight LAMP = TestBlockLights.light("{\"light_color\": \"#57D9F2\"}", Map.of(), 10);
    private static final int SECTION = 16;
    /** A frame's budget, and a clock step that spends a third of it. */
    private static final long BUDGET = 300_000L;
    private static final long SLOW = BUDGET / 3;

    private LightRegistry registry;
    private BlockLightSections sections;
    /** The level: the blocks with a light in each section, by its section coordinates. */
    private final Map<List<Integer>, List<int[]>> level = new HashMap<>();
    private int sectionsRead;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        sections = new BlockLightSections();
    }

    @Test
    void sparseSectionsShareOnePlacementBudget() {
        for (int x = -2; x < 2; x++) {
            for (int z = -2; z < 2; z++) {
                put(x * SECTION, 64, z * SECTION);
            }
        }
        sections.frame(this::read, 0, 64, 0, () -> sections.lightsPlaced() == 0 ? 0L : BUDGET);
        assertEquals(15, sections.lightsPlaced());
        frame(0, 64, 0);
        assertEquals(16, sections.lightsPlaced());
    }

    @Test
    void eachBlockFoundIsGivenItsLightWhereItStands() {
        put(3, 64, 5);
        put(-20, 70, 40);
        frame(0, 64, 0);
        assertEquals(2, sections.lightsPlaced());
        assertEquals(2, registry.count());
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 16, 0F);
        assertTrue(drawn.stream().anyMatch(light -> light.x1() == 3.5 && light.y1() == 64.5 && light.z1() == 5.5));
    }

    @Test
    void blocksSideBySideAlongXAreLitAsOneSegmentFromTheFirstToTheLast() {
        for (int x = 2; x < 12; x++) {
            put(x, 64, 5);
        }
        put(2, 64, 6);
        frame(0, 64, 0);
        assertEquals(11, sections.blocksFound());
        assertEquals(2, sections.lightsPlaced());
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 16, 0F);
        assertTrue(drawn.stream().anyMatch(light -> light.x1() == 2.5 && light.x2() == 11.5 && light.z2() == 5.5));
        level.get(List.of(0, 4, 0)).remove(4);
        sections.blockChanged(6, 64, 5, false);
        frame(0, 64, 0);
        assertEquals(3, sections.lightsPlaced());
    }

    @Test
    void aBlockGoneLosesItsLightAndTheOthersKeepTheirs() {
        put(3, 64, 5);
        put(5, 64, 5);
        frame(0, 64, 0);
        TestEngine.frame(registry, 16, 0F);
        level.get(List.of(0, 4, 0)).remove(0);
        sections.blockChanged(3, 64, 5, false);
        frame(0, 64, 0);
        assertEquals(1, sections.lightsPlaced());
        assertEquals(1, registry.count());
    }

    @Test
    void aBlockChangingInASectionWithoutListedBlocksHasNothingReadAgain() {
        put(3, 64, 5);
        frame(0, 64, 0);
        frame(0, 64, 0);
        int read = sectionsRead;
        sections.blockChanged(40, 64, 40, false);
        frame(0, 64, 0);
        assertEquals(read + 1, sectionsRead, "only the one section a frame reads again in turn");
    }

    @Test
    void aChunkLeavingOrASectionPassingOutOfTheWindowTakesItsLightsAway() {
        put(3, 64, 5);
        put(40, 64, 5);
        frame(0, 64, 0);
        level.remove(List.of(0, 4, 0));
        sections.chunkLeft(0, 0);
        assertEquals(1, sections.lightsPlaced());
        frame(1000, 64, 0);
        assertEquals(0, sections.lightsPlaced());
        assertEquals(0, registry.count());
    }

    @Test
    void pastTheMostPlacedTheNearestSectionsBlocksKeepTheirLights() {
        for (int section = 0; section < 6; section++) {
            fillLayer(-3 + section, 4, 0);
        }
        frame(-12, 64, 8);
        assertEquals(6 * BlockLightSections.MOST_IN_SECTION, sections.lightsFound());
        assertEquals(BlockLightSections.MOST_PLACED, sections.lightsPlaced());
        assertEquals(BlockLightSections.MOST_IN_SECTION, placedIn(-3));
        assertEquals(0, placedIn(1));
        assertEquals(0, placedIn(2));
        frame(12, 64, 8);
        assertEquals(BlockLightSections.MOST_PLACED, sections.lightsPlaced());
        assertEquals(0, placedIn(-3));
        assertEquals(BlockLightSections.MOST_IN_SECTION, placedIn(2));
    }

    @Test
    void theNearestSectionsTakeOverWithoutEverPlacingMoreThanTheMost() {
        for (int section = 0; section < 6; section++) {
            fillLayer(-3 + section, 4, 0);
        }
        frame(-12, 64, 8);
        AtomicLong clock = new AtomicLong();
        sections.frame(this::read, 12, 64, 8, () -> clock.getAndAdd(SLOW));
        assertTrue(registry.count() <= BlockLightSections.MOST_PLACED, registry.count() + " lights placed");
        assertTrue(placedIn(1) > 0, "the frame placed some of the nearer sections' lights");
    }

    @Test
    void aFrameReadsAndPlacesOnlyAsItsBudgetAllows() {
        for (int section = 0; section < 3; section++) {
            fillLayer(section, 4, 0);
        }
        AtomicLong clock = new AtomicLong();
        sections.frame(this::read, 8, 64, 8, () -> clock.getAndAdd(SLOW));
        assertTrue(sectionsRead <= 4, sectionsRead + " sections read in a frame");
        assertTrue(sections.lightsPlaced() < 3 * BlockLightSections.MOST_IN_SECTION);
        for (int frames = 0; frames < 600; frames++) {
            sections.frame(this::read, 8, 64, 8, () -> clock.getAndAdd(SLOW));
        }
        assertEquals(3 * BlockLightSections.MOST_IN_SECTION, sections.lightsPlaced());
    }

    /** A frame from that place with all the time it wants. */
    private void frame(double x, double y, double z) {
        sections.frame(this::read, x, y, z, () -> 0L);
    }

    private void put(int x, int y, int z) {
        level.computeIfAbsent(List.of(x >> 4, y >> 4, z >> 4), section -> new ArrayList<>())
            .add(new int[] {x, y, z});
    }

    /** Puts as many blocks as a section keeps lights in a section's two lowest layers, none beside another along x. */
    private void fillLayer(int sectionX, int sectionY, int sectionZ) {
        for (int block = 0; block < BlockLightSections.MOST_IN_SECTION; block++) {
            put(sectionX * SECTION + block % 8 * 2, sectionY * SECTION + block / 128,
                sectionZ * SECTION + block / 8 % SECTION);
        }
    }

    private void read(int sectionX, int sectionY, int sectionZ, BlockLightSections.Found into) {
        sectionsRead++;
        for (int[] block : level.getOrDefault(List.of(sectionX, sectionY, sectionZ), List.of())) {
            into.add(block[0], block[1], block[2], LAMP);
        }
    }

    /** How many lights are placed in the sections of that x. */
    private long placedIn(int sectionX) {
        return registry.frame(new Viewpoint(0, 64, 8, 0F, 1000, Sight.EVERYTHING), 4096, LightKind.all()).stream()
            .filter(light -> (int) Math.floor(light.x1()) >> 4 == sectionX).count();
    }
}
