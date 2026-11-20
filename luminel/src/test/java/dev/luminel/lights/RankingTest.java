package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Which lights are drawn when more are placed than a backend takes: those out of reach left out, those in sight first,
 * then priority, then what each adds to the picture (luminance times intensity times reach squared over distance
 * squared), a light already drawn keeping its place against one a little better. The best few match a full sort, ties
 * going to the light gathered first.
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
        owner.group().add(PointLight.at(edge - 1, 0, 0).reach(8));
        owner.group().add(PointLight.at(edge + 1, 0, 0).reach(8));
        assertEquals(Set.of(edge - 1), xs(TestEngine.frame(registry, 8, 0F)));
    }

    @Test
    void onlyLightsInReachAreAskedWhetherTheyAreInSight() {
        double edge = TestEngine.VIEW_DISTANCE + 8;
        owner.group().add(PointLight.at(edge - 1, 0, 0).reach(8));
        owner.group().add(PointLight.at(edge + 1, 0, 0).reach(8));
        int[] asked = {0};
        TestEngine.frame(registry, 8, 0F, (minX, minY, minZ, maxX, maxY, maxZ) -> ++asked[0] > 0);
        assertEquals(1, asked[0], "the light out of reach left out before its sight is asked");
    }

    @Test
    void aLightInSightWinsOverAHigherPriorityNearerBrighterLightOutOfSight() {
        owner.group().priority(LightPriority.HIGH).add(PointLight.at(-10, 0, 0).reach(4));
        owner.group().priority(LightPriority.LOW).add(PointLight.at(30, 0, 0).reach(4).intensity(0.1F));
        owner.group().add(PointLight.at(-3, 0, 0).reach(2));
        assertEquals(Set.of(30.0), xs(TestEngine.frame(registry, 1, 0F, AHEAD)));
    }

    @Test
    void aLightOutOfSightKeepsItsPlaceWhileTheBackendHasRoom() {
        owner.group().add(PointLight.at(-10, 0, 0).reach(4));
        owner.group().add(PointLight.at(10, 0, 0).reach(4));
        for (int tick = 0; tick < 8; tick++) {
            registry.tick();
            TestEngine.frame(registry, 8, 0F, AHEAD);
        }
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 8, 0F, AHEAD);
        assertEquals(Set.of(-10.0, 10.0), xs(drawn));
        assertEquals(List.of(1F, 1F), drawn.stream().map(DrawnLight::fade).toList());
    }

    @Test
    void aHigherPriorityWinsOverANearerBrighterLight() {
        owner.group().priority(LightPriority.LOW).add(PointLight.at(1, 0, 0).reach(32));
        owner.group().priority(LightPriority.HIGH).add(PointLight.at(40, 0, 0).reach(2).intensity(0.1F));
        owner.group().add(PointLight.at(2, 0, 0).reach(32));
        assertEquals(Set.of(40.0, 2.0), xs(TestEngine.frame(registry, 2, 0F)));
    }

    @Test
    void theLightsAddingMostToThePictureWin() {
        owner.group().add(PointLight.at(30, 0, 0).reach(8));
        owner.group().add(PointLight.at(3, 0, 0).reach(8));
        owner.group().add(PointLight.at(10, 0, 0).reach(16));
        owner.group().add(PointLight.at(4, 0, 0).reach(8).intensity(0.05F));
        assertEquals(Set.of(3.0, 10.0), xs(TestEngine.frame(registry, 2, 0F)));
    }

    @Test
    void aLightDrawnKeepsItsPlaceAgainstOneOnlyALittleBetter() {
        owner.group().add(PointLight.at(10, 0, 0).reach(8));
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, 1);
        }
        owner.group().add(PointLight.at(9, 0, 0).reach(8));
        for (int tick = 0; tick < 8; tick++) {
            assertEquals(Set.of(10.0), xs(TestEngine.tickAndFrame(registry, 1)));
        }
    }

    @Test
    void aDimColourAtFullIntensityRanksBelowWhite() {
        owner.group().add(PointLight.at(-3, 0, 0).colour(0x202020));
        owner.group().add(PointLight.at(3, 0, 0).colour(0xFFFFFF));
        assertEquals(Set.of(3.0), xs(TestEngine.frame(registry, 1, 0F)));
    }

    @Test
    void aSegmentWhoseColourRunsRanksByItsBrighterEnd() {
        owner.group().add(SegmentLight.between(-3, 0, -1, -3, 0, 1).colours(0x202020, 0xFFFFFF));
        owner.group().add(PointLight.at(3, 0, 0).colour(0xC0C0C0));
        assertEquals(Set.of(-3.0), xs(TestEngine.frame(registry, 1, 0F)), "white at one end wins over light grey");
        LightRegistry darker = TestEngine.freshRegistry();
        owner.group().add(SegmentLight.between(-3, 0, -1, -3, 0, 1).colours(0x202020, 0x808080));
        owner.group().add(PointLight.at(3, 0, 0).colour(0xC0C0C0));
        assertEquals(Set.of(3.0), xs(TestEngine.frame(darker, 1, 0F)), "mid grey at its brighter end loses");
    }

    @Test
    void howBrightALightIsIsItsColoursLuminanceTimesItsIntensity() {
        owner.group().add(PointLight.at(-3, 0, 0).colour(0xFFFFFF).intensity(0.25F));
        owner.group().add(PointLight.at(3, 0, 0).colour(0x808080));
        assertEquals(Set.of(3.0), xs(TestEngine.frame(registry, 1, 0F)), "mid grey at full intensity, 0.5, wins");
        LightRegistry blue = TestEngine.freshRegistry();
        owner.group().add(PointLight.at(-3, 0, 0).colour(0x0000FF));
        owner.group().add(PointLight.at(3, 0, 0).colour(0xFFFFFF).intensity(0.25F));
        assertEquals(Set.of(3.0), xs(TestEngine.frame(blue, 1, 0F)), "white at a quarter wins over blue, 0.07");
    }

    @Test
    void aLightAPosePutsNowhereTakesNoPlace() {
        owner.group().follow(TestEngine.NOWHERE).add(PointLight.at(0, 0, 0));
        owner.group().add(PointLight.at(30, 0, 0).intensity(0.1F));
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
