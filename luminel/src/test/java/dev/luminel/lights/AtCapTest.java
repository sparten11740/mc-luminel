package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.BlockBox;
import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The last frame's ranking around the backend's cap, as {@code /luminel lights cap} lists it: the places from ten below
 * the cap to ten past it, those inside the lights the frame chose, even once a priority has changed; one owner's
 * lights nearest the cap by their places among all; nothing at a cap when fewer lights were ranked; the box's allowance
 * in the ranked reach; and asking leaves the frame's ranking as it was.
 */
class AtCapTest {
    private static final int CAP = 20;
    private static final int AROUND = 10;
    /** Sight of everything ahead of the camera, which looks along positive x from the origin. */
    private static final Sight AHEAD = (minX, minY, minZ, maxX, maxY, maxZ) -> maxX > 0;

    private LightRegistry registry;
    private HandleLightGroup group;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        group = LuminelApi.owner("mymod").newHandleGroup();
    }

    @Test
    void theWindowRunsFromTenBelowTheCapToTenPastIt() {
        addInARow(group, 1, 40, 1);
        settle(CAP);
        Inspection.AtCap ranking = Inspection.atCap(registry, null, AROUND);
        assertTrue(ranking.reached());
        assertEquals(40, ranking.ranked());
        assertEquals(placesFrom(CAP - AROUND, CAP), places(ranking.inside()), "up to the cap");
        assertEquals(placesFrom(CAP + 1, CAP + AROUND), places(ranking.past()), "past it");
        List<Inspection.RankedRow> window = new ArrayList<>(ranking.inside());
        window.addAll(ranking.past());
        for (int at = 0; at < window.size(); at++) {
            Inspection.RankedRow row = window.get(at);
            assertEquals(row.place(), row.row().light().x1(), "the nearer ranks higher");
            assertTrue(at == 0 || row.contribution() < window.get(at - 1).contribution());
        }
        assertTrue(ranking.inside().stream().allMatch(row -> row.row().state().drawn()));
        assertTrue(ranking.past().stream().allMatch(row -> row.row().state() == LightReason.PAST_CAP));
    }

    @Test
    void theLightsInsideTheCapAreThoseTheFrameChose() {
        HandleLightGroup high = LuminelApi.owner("mymod").newHandleGroup().priority(LightPriority.HIGH);
        Random random = new Random(7);
        for (int light = 0; light < 60; light++) {
            PointLight lamp = PointLight.at(random.nextDouble() * 60 - 30, random.nextDouble() * 20,
                random.nextDouble() * 60 - 30).color(random.nextInt(0x1000000));
            (light % 4 == 0 ? high : group).add(lamp);
        }
        TestEngine.frame(registry, CAP, 0F, AHEAD);
        Inspection.AtCap ranking = Inspection.atCap(registry, null, 60);
        assertEquals(placesFrom(1, CAP), places(ranking.inside()));
        assertTrue(ranking.inside().stream().allMatch(row -> ((PlacedLight) row.row().light()).chosen));
        assertTrue(ranking.past().stream().noneMatch(row -> ((PlacedLight) row.row().light()).chosen));
        assertTrue(ranking.inside().stream().anyMatch(row -> row.priority() == LightPriority.HIGH));
    }

    @Test
    void aPriorityChangedSinceTheFrameMovesNoLightAcrossTheCap() {
        addInARow(group, 1, CAP, 1);
        HandleLightGroup far = LuminelApi.owner("mymod").newHandleGroup();
        addInARow(far, CAP + 1, CAP, 1);
        settle(CAP);
        far.priority(LightPriority.HIGH);
        Inspection.AtCap ranking = Inspection.atCap(registry, null, AROUND);
        assertTrue(ranking.inside().stream().allMatch(row -> row.row().state().drawn()), "the frame's own choice");
        assertEquals(placesFrom(CAP + 1, CAP + AROUND), places(ranking.past()));
        assertTrue(ranking.past().stream().allMatch(row -> row.priority() == LightPriority.HIGH));
    }

    @Test
    void anOwnerIsListedNearTheCapByItsPlacesAmongAll() {
        addInARow(group, 1, 30, 2);
        addInARow(LuminelApi.owner("another-mod").newHandleGroup(), 2, 30, 2);
        settle(30);
        Inspection.AtCap ranking = Inspection.atCap(registry, "mymod", AROUND);
        assertEquals(60, ranking.ranked());
        assertEquals(30, ranking.asked());
        assertEquals(IntStream.rangeClosed(6, 15).map(at -> 2 * at - 1).boxed().toList(), places(ranking.inside()),
            "its lights nearest the cap, not its first");
        assertEquals(IntStream.rangeClosed(16, 25).map(at -> 2 * at - 1).boxed().toList(), places(ranking.past()));
        assertTrue(ranking.past().stream().allMatch(row -> row.row().owner().equals("mymod")));
        Inspection.AtCap none = Inspection.atCap(registry, "nobody", AROUND);
        assertEquals(0, none.asked());
        assertTrue(none.inside().isEmpty() && none.past().isEmpty());
    }

    @Test
    void withFewerLightsRankedThanTheCapNothingIsAtIt() {
        addInARow(group, 1, 5, 1);
        settle(8);
        Inspection.AtCap ranking = Inspection.atCap(registry, null, AROUND);
        assertFalse(ranking.reached());
        assertEquals(5, ranking.ranked());
        assertEquals(8, ranking.cap());
        settle(0);
        assertFalse(Inspection.atCap(registry, null, AROUND).reached(), "nothing draws");
    }

    @Test
    void theRankedReachAddsHalfTheBoxDiagonal() {
        BlockBox sign = BlockBox.of(3, 3, 3, 0, 2, 3);
        group.add(PointLight.at(1.5, 2.5, 3.5).standsIn(true).standInBox(sign));
        group.add(PointLight.at(-1.5, 2.5, 3.5));
        settle(1);
        Inspection.AtCap ranking = Inspection.atCap(registry, null, AROUND);
        Inspection.RankedRow boxed = ranking.inside().get(0);
        Inspection.RankedRow plain = ranking.past().get(0);
        assertEquals(sign, boxed.row().light().standInBox());
        assertEquals(boxed.row().light().reach() + Math.sqrt(4 * 4 + 2 * 2 + 1) / 2, boxed.rankedReach(), 1e-9);
        assertEquals(plain.row().light().reach(), plain.rankedReach(), 1e-9);
    }

    @Test
    void askingRanksACopyAndLeavesTheFramesCandidatesAsGathered() {
        addInARow(group, 40, 40, -1);
        settle(CAP);
        Inspection.atCap(registry, null, AROUND);
        List<PlacedLight> candidates = registry.rankedLights();
        for (int at = 0; at < candidates.size(); at++) {
            assertEquals(at, candidates.get(at).gathered);
        }
        assertEquals(40.0, candidates.get(0).x1(), "the farthest, added first, gathered first");
    }

    /** Adds that many lights along x from {@code from}, {@code step} blocks apart. */
    private static void addInARow(HandleLightGroup to, int from, int count, int step) {
        for (int light = 0; light < count; light++) {
            to.add(PointLight.at(from + light * step, 0, 0));
        }
    }

    /** A few ticks, each with a frame, for a backend taking {@code maxLights}, so fades finish. */
    private void settle(int maxLights) {
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, maxLights);
        }
    }

    private static List<Integer> places(List<Inspection.RankedRow> rows) {
        return rows.stream().map(Inspection.RankedRow::place).toList();
    }

    private static List<Integer> placesFrom(int first, int last) {
        return IntStream.rangeClosed(first, last).boxed().toList();
    }
}
