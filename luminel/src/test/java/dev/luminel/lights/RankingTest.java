package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Which lights are drawn when more are placed than a backend takes: those out of reach left out, those in sight first,
 * then priority, then what each adds to the picture (luminance times intensity, any share of its blocks' light and the
 * lights it counts as, more for a gentler falloff, times reach squared over distance squared, the reach out from any
 * box it stands in for), a light already drawn keeping its place against one a little better. The best few match a full
 * sort, ties going to the light placed first along x, y and z, then to the one gathered first.
 */
class RankingTest {
    /** Sight of everything ahead of the camera, which looks along positive x from the origin. */
    private static final Sight AHEAD = (minX, minY, minZ, maxX, maxY, maxZ) -> maxX > 0;

    private LightRegistry registry;
    private LightOwner owner;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        owner = LuminelApi.owner("mymod");
    }

    @Test
    void lightsBeyondTheViewDistanceAndTheirReachAreLeftOut() {
        double edge = TestEngine.VIEW_DISTANCE + 8;
        owner.newHandleGroup().add(PointLight.at(edge - 1, 0, 0).reach(8));
        owner.newHandleGroup().add(PointLight.at(edge + 1, 0, 0).reach(8));
        assertEquals(Set.of(edge - 1), xs(TestEngine.frame(registry, 8, 0F)));
    }

    @Test
    void onlyLightsInReachAreAskedWhetherTheyAreInSight() {
        double edge = TestEngine.VIEW_DISTANCE + 8;
        owner.newHandleGroup().add(PointLight.at(edge - 1, 0, 0).reach(8));
        owner.newHandleGroup().add(PointLight.at(edge + 1, 0, 0).reach(8));
        int[] asked = {0};
        TestEngine.frame(registry, 8, 0F, (minX, minY, minZ, maxX, maxY, maxZ) -> ++asked[0] > 0);
        assertEquals(1, asked[0], "the light out of reach left out before its sight is asked");
    }

    @Test
    void aLightInSightWinsOverAHigherPriorityNearerBrighterLightOutOfSight() {
        owner.newHandleGroup().priority(LightPriority.HIGH).add(PointLight.at(-10, 0, 0).reach(4));
        owner.newHandleGroup().priority(LightPriority.LOW).add(PointLight.at(30, 0, 0).reach(4).intensity(0.1F));
        owner.newHandleGroup().add(PointLight.at(-3, 0, 0).reach(2));
        assertEquals(Set.of(30.0), xs(TestEngine.frame(registry, 1, 0F, AHEAD)));
    }

    @Test
    void aLightOutOfSightKeepsItsPlaceWhileTheBackendHasRoom() {
        owner.newHandleGroup().add(PointLight.at(-10, 0, 0).reach(4));
        owner.newHandleGroup().add(PointLight.at(10, 0, 0).reach(4));
        for (int tick = 0; tick < 8; tick++) {
            registry.tick(true);
            TestEngine.frame(registry, 8, 0F, AHEAD);
        }
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 8, 0F, AHEAD);
        assertEquals(Set.of(-10.0, 10.0), xs(drawn));
        assertEquals(List.of(1F, 1F), drawn.stream().map(DrawnLight::fade).toList());
    }

    @Test
    void aLightStandingInRanksByItsShareOfItsBlocksLight() {
        owner.newHandleGroup().add(PointLight.at(10, 0, 0).reach(8).standsIn(true).standInShare(0.1F));
        owner.newHandleGroup().add(PointLight.at(20, 0, 0).reach(8));
        assertEquals(Set.of(20.0), xs(TestEngine.frame(registry, 1, 0F)),
            "a tenth of its block's light at 10 blocks adds less than a whole light at 20");
    }

    @Test
    void aShareCountsInRankingOnlyForALightToldToStandIn() {
        owner.newHandleGroup().add(PointLight.at(10, 0, 0).reach(8).standInShare(0.1F));
        owner.newHandleGroup().add(PointLight.at(20, 0, 0).reach(8));
        assertEquals(Set.of(10.0), xs(TestEngine.frame(registry, 1, 0F)));
    }

    @Test
    void aLightCountingAsFourRanksAsEightAtHalfAShare() {
        PointLight tube = PointLight.at(10, 0, 0).reach(8).standsIn(true);
        assertEquals(8 * PlacedLight.drawnIntensity(tube.standInShare(0.5F)),
            PlacedLight.drawnIntensity(tube.countsAs(4F)), 8F / DrawnLight.PART_STEPS,
            "to the step a share is drawn in");
        owner.newHandleGroup().add(PointLight.at(10, 0, 0).reach(8).countsAs(4F));
        owner.newHandleGroup().add(PointLight.at(6, 0, 0).reach(8));
        assertEquals(Set.of(10.0), xs(TestEngine.frame(registry, 1, 0F)),
            "four lights at 10 blocks add more than one at 6");
    }

    @Test
    void theGentlestFalloffRanksAsThreeLights() {
        owner.newHandleGroup().add(PointLight.at(10, 0, 0).reach(8).falloff(0F));
        owner.newHandleGroup().add(PointLight.at(-10, 0, 0).reach(8).countsAs(2.9F));
        assertEquals(Set.of(10.0), xs(TestEngine.frame(registry, 1, 0F)), "above 2.9 lights with the usual one");
        LightRegistry more = TestEngine.freshRegistry();
        owner.newHandleGroup().add(PointLight.at(10, 0, 0).reach(8).falloff(0F));
        owner.newHandleGroup().add(PointLight.at(-10, 0, 0).reach(8).countsAs(3.1F));
        assertEquals(Set.of(-10.0), xs(TestEngine.frame(more, 1, 0F)), "below 3.1");
    }

    @Test
    void aHigherPriorityWinsOverANearerBrighterLight() {
        owner.newHandleGroup().priority(LightPriority.LOW).add(PointLight.at(1, 0, 0).reach(32));
        owner.newHandleGroup().priority(LightPriority.HIGH).add(PointLight.at(40, 0, 0).reach(2).intensity(0.1F));
        owner.newHandleGroup().add(PointLight.at(2, 0, 0).reach(32));
        assertEquals(Set.of(40.0, 2.0), xs(TestEngine.frame(registry, 2, 0F)));
    }

    @Test
    void theLightsAddingMostToThePictureWin() {
        owner.newHandleGroup().add(PointLight.at(30, 0, 0).reach(8));
        owner.newHandleGroup().add(PointLight.at(3, 0, 0).reach(8));
        owner.newHandleGroup().add(PointLight.at(10, 0, 0).reach(16));
        owner.newHandleGroup().add(PointLight.at(4, 0, 0).reach(8).intensity(0.05F));
        assertEquals(Set.of(3.0, 10.0), xs(TestEngine.frame(registry, 2, 0F)));
    }

    @Test
    void aLightDrawnKeepsItsPlaceAgainstOneOnlyALittleBetter() {
        owner.newHandleGroup().add(PointLight.at(10, 0, 0).reach(8));
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, 1);
        }
        owner.newHandleGroup().add(PointLight.at(9, 0, 0).reach(8));
        for (int tick = 0; tick < 8; tick++) {
            assertEquals(Set.of(10.0), xs(TestEngine.tickAndFrame(registry, 1)));
        }
    }

    @Test
    void aLightALittleBetterTakesThePlaceOnceItHasBeenBetterForASecond() {
        owner.newHandleGroup().add(PointLight.at(10, 0, 0).reach(8));
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, 1);
        }
        owner.newHandleGroup().add(PointLight.at(9, 0, 0).reach(8));
        for (int tick = 0; tick < Selection.DUE_TICKS - 1; tick++) {
            assertEquals(Set.of(10.0), xs(TestEngine.tickAndFrame(registry, 1)), "tick " + tick);
        }
        for (int tick = 0; tick < 8; tick++) {
            TestEngine.tickAndFrame(registry, 1);
        }
        assertEquals(Set.of(9.0), xs(TestEngine.tickAndFrame(registry, 1)));
    }

    @Test
    void aLightOnlyNowAndThenBetterNeverTakesThePlace() {
        owner.newHandleGroup().add(PointLight.at(10, 0, 0).reach(8));
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, 1);
        }
        LightHandle rival = owner.newHandleGroup().add(PointLight.at(9, 0, 0).reach(8));
        for (int tick = 0; tick < 10 * Selection.DUE_TICKS; tick++) {
            rival.set(PointLight.at(9, 0, 0).reach(8).intensity(tick % 10 < 8 ? 1F : 0.5F));
            assertEquals(Set.of(10.0), xs(TestEngine.tickAndFrame(registry, 1)), "tick " + tick);
        }
    }

    @Test
    void lightsComingInAnyOrderEndAsTheSameLights() {
        List<double[]> places = field(new Random(5));
        List<Set<Double>> ends = new ArrayList<>();
        for (int order = 0; order < 3; order++) {
            LightRegistry fresh = TestEngine.freshRegistry();
            List<double[]> shuffled = new ArrayList<>(places);
            Collections.shuffle(shuffled, new Random(order));
            placeInTurn(fresh, LuminelApi.owner("order" + order), shuffled);
            ends.add(settled(fresh, 64));
        }
        assertEquals(64, ends.get(0).size());
        assertEquals(ends.get(0), ends.get(1));
        assertEquals(ends.get(0), ends.get(2));
    }

    @Test
    void lightsComeBackToTheSameAfterTheCapGoesDownAndUp() {
        placeInTurn(registry, owner, field(new Random(6)));
        Set<Double> before = settled(registry, 64);
        settled(registry, 16);
        assertEquals(before, settled(registry, 64));
    }

    /** Places the lights forty at a time, four ticks apart, as a base built or a world loading brings them in. */
    private static void placeInTurn(LightRegistry registry, LightOwner owner, List<double[]> places) {
        for (int at = 0; at < places.size(); at += 40) {
            places.subList(at, Math.min(at + 40, places.size())).forEach(place -> owner.newHandleGroup()
                .add(PointLight.at(place[0], place[1], place[2]).reach(15).color((int) place[3])));
            for (int tick = 0; tick < 4; tick++) {
                TestEngine.tickAndFrame(registry, 64);
            }
        }
    }

    /** Lights scattered over a floor round the camera, four colors, as {x, y, z, color}; their xs all differ. */
    private static List<double[]> field(Random random) {
        int[] colors = {0xFFAA55, 0x55FFFF, 0x99FF66, 0xFF66CC};
        List<double[]> places = new ArrayList<>();
        for (int at = 0; at < 300; at++) {
            places.add(new double[] {random.nextDouble() * 80 - 40 + at * 1e-6, -2 - random.nextInt(3),
                random.nextDouble() * 80 - 40, colors[at % colors.length]});
        }
        return places;
    }

    /** The lights drawn once the frames have run on for two {@link Selection#DUE_TICKS} at that cap, by x. */
    private static Set<Double> settled(LightRegistry registry, int maxLights) {
        for (int tick = 0; tick < 2 * Selection.DUE_TICKS; tick++) {
            TestEngine.tickAndFrame(registry, maxLights);
        }
        return xs(TestEngine.tickAndFrame(registry, maxLights));
    }

    @Test
    void ofTwoLightsAddingAlikeTheSameIsDrawnWhicheverCameFirst() {
        for (double[][] order : new double[][][] {{{4, 0, 3}, {3, 0, 4}}, {{3, 0, 4}, {4, 0, 3}}}) {
            LightRegistry fresh = TestEngine.freshRegistry();
            LightOwner placing = LuminelApi.owner("mymod");
            for (double[] place : order) {
                placing.newHandleGroup().add(PointLight.at(place[0], place[1], place[2]));
                TestEngine.tickAndFrame(fresh, 1);
            }
            assertEquals(Set.of(3.0), settled(fresh, 1), "the one placed first along x");
        }
    }

    @Test
    void aDimColorAtFullIntensityRanksBelowWhite() {
        owner.newHandleGroup().add(PointLight.at(-3, 0, 0).color(0x202020));
        owner.newHandleGroup().add(PointLight.at(3, 0, 0).color(0xFFFFFF));
        assertEquals(Set.of(3.0), xs(TestEngine.frame(registry, 1, 0F)));
    }

    @Test
    void aSegmentWhoseColorRunsRanksByItsBrighterEnd() {
        owner.newHandleGroup().add(SegmentLight.between(-3, 0, -1, -3, 0, 1).colors(0x202020, 0xFFFFFF));
        owner.newHandleGroup().add(PointLight.at(3, 0, 0).color(0xC0C0C0));
        assertEquals(Set.of(-3.0), xs(TestEngine.frame(registry, 1, 0F)), "white at one end wins over light gray");
        LightRegistry darker = TestEngine.freshRegistry();
        owner.newHandleGroup().add(SegmentLight.between(-3, 0, -1, -3, 0, 1).colors(0x202020, 0x808080));
        owner.newHandleGroup().add(PointLight.at(3, 0, 0).color(0xC0C0C0));
        assertEquals(Set.of(3.0), xs(TestEngine.frame(darker, 1, 0F)), "mid gray at its brighter end loses");
    }

    @Test
    void howBrightALightIsIsItsColorsLuminanceTimesItsIntensity() {
        owner.newHandleGroup().add(PointLight.at(-3, 0, 0).color(0xFFFFFF).intensity(0.25F));
        owner.newHandleGroup().add(PointLight.at(3, 0, 0).color(0x808080));
        assertEquals(Set.of(3.0), xs(TestEngine.frame(registry, 1, 0F)), "mid gray at full intensity, 0.5, wins");
        LightRegistry blue = TestEngine.freshRegistry();
        owner.newHandleGroup().add(PointLight.at(-3, 0, 0).color(0x0000FF));
        owner.newHandleGroup().add(PointLight.at(3, 0, 0).color(0xFFFFFF).intensity(0.25F));
        assertEquals(Set.of(3.0), xs(TestEngine.frame(blue, 1, 0F)), "white at a quarter wins over blue, 0.07");
    }

    @Test
    void aLightAPosePutsNowhereTakesNoPlace() {
        owner.newHandleGroup().follow(TestEngine.NOWHERE).add(PointLight.at(0, 0, 0));
        owner.newHandleGroup().add(PointLight.at(30, 0, 0).intensity(0.1F));
        assertEquals(Set.of(30.0), xs(TestEngine.frame(registry, 1, 0F)));
    }

    @Test
    void aContributionThatIsNoNumberRanksLast() {
        Group group = new Group(owner, 1);
        PlacedLight nowhere = new PlacedLight(null, group, PointLight.at(0, 0, 0), 0);
        PlacedLight faint = new PlacedLight(null, group, PointLight.at(0, 0, 0), 0);
        nowhere.contribution = Double.NaN;
        faint.gathered = 1;
        assertEquals(List.of(faint, nowhere), new Ranking().best(List.of(nowhere, faint), 2));
    }

    @Test
    void theBestFoundWithoutRankingAllAreThoseAFullSortRanksFirst() {
        Comparator<PlacedLight> fullRanking = Comparator.comparing((PlacedLight light) -> light.inSight).reversed()
            .thenComparing(Comparator.comparing((PlacedLight light) -> light.group.priority).reversed())
            .thenComparing(Comparator.comparingDouble((PlacedLight light) -> light.contribution).reversed());
        Ranking ranking = new Ranking();
        Random random = new Random(11);
        for (int round = 0; round < 300; round++) {
            List<PlacedLight> candidates = randomCandidates(random, random.nextInt(600), round % 3 == 0);
            List<PlacedLight> sorted = new ArrayList<>(candidates);
            sorted.sort(fullRanking);
            int most = random.nextInt(300);
            assertEquals(sorted.subList(0, Math.min(most, sorted.size())), ranking.best(candidates, most));
        }
    }

    /** Lights as the frame gathers them, in sight or not, of any priority, adding few values or many, so ties come. */
    private List<PlacedLight> randomCandidates(Random random, int count, boolean fewValues) {
        List<Group> groups = new ArrayList<>();
        for (LightPriority priority : LightPriority.values()) {
            Group group = new Group(owner, groups.size() + 1);
            group.priority = priority;
            groups.add(group);
        }
        List<PlacedLight> candidates = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            PlacedLight light = new PlacedLight(null, groups.get(random.nextInt(groups.size())), PointLight.at(0, 0, 0),
                0);
            light.inSight = random.nextBoolean();
            light.contribution = fewValues ? random.nextInt(4) : random.nextDouble();
            light.gathered = at;
            candidates.add(light);
        }
        return candidates;
    }

    /** The first ends' x of the lights drawn, which tell the tests' lights apart. */
    private static Set<Double> xs(List<? extends DrawnLight> drawn) {
        return drawn.stream().map(DrawnLight::x1).collect(Collectors.toSet());
    }
}
