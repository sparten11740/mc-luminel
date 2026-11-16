package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import dev.luminel.render.BlockLightSections;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.joml.Matrix4d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The caps on one owner's lights. Past the most a frame looks at, the owner's lights farthest from the camera are set
 * aside, whatever order they came in: kept, their handles live, but not drawn; a light placed later comes into play if
 * it lies nearer than the farthest kept, and as the camera moves the nearest come back. A group whose lights are all
 * set aside has its pose asked only as they are chosen again, and one whose pose puts them nowhere has them set aside
 * first; an owner falling back within the cap has every light in play at once, and lights set aside may be removed,
 * leased out or dropped by a set like any other. Past the most it
 * may keep, a light is not placed, its handle coming back removed and nothing thrown, while other owners place theirs
 * as before; lights taken away, one by one, by a group's set or by clearing, give the owner its room back. The lights
 * resource packs give blocks place fewer than a frame looks at, so they are only ever set aside by their own choice of
 * the nearest.
 */
class OwnerCapTest {
    /** A backend taking more lights than one owner has in play, so that every light in play and in reach is drawn. */
    private static final int ROOMY_BACKEND = 2 * LightRegistry.MOST_LIGHTS_PER_OWNER;
    /** How far the frames' game draws the world here, in blocks, so that every light of the square is in reach. */
    private static final double VIEW_DISTANCE = 256;
    /** The side of a square of lights a block apart round the origin, holding more than a frame looks at. */
    private static final int SIDE = 70;
    /** A lease longer than the frames that settle the lights, in client ticks. */
    private static final int LEASE_TICKS = 8;
    /** The lights a group's set keeps of a whole square. */
    private static final int STRIP_KEPT = 10;

    private LightRegistry registry;
    private LightOwner owner;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        owner = LuminelApi.owner("mymod");
    }

    @Test
    void pastWhatAFrameLooksAtTheFarthestAreSetAsideWhateverOrderTheyCameIn() {
        List<LightHandle> handles = new ArrayList<>();
        square().stream().sorted(Comparator.comparingDouble(OwnerCapTest::distanceFromOrigin).reversed())
            .forEach(light -> handles.add(owner.group().add(light)));
        List<? extends DrawnLight> drawn = settleAt(0);
        assertEquals(LightRegistry.MOST_LIGHTS_PER_OWNER, drawn.size());
        assertTrue(handles.stream().noneMatch(LightHandle::removed), "no light refused");
        double farthestDrawn = drawn.stream().mapToDouble(light -> Math.hypot(light.x1(), light.z1())).max().orElse(0);
        double nearestLeft = handles.stream().filter(handle -> !handle.drawn())
            .mapToDouble(handle -> distanceFromOrigin(handle.light())).min().orElse(0);
        assertTrue(farthestDrawn <= nearestLeft, farthestDrawn + " drawn, " + nearestLeft + " set aside");
        assertEquals(LightState.SET_ASIDE, Inspection.lights(registry, null, SIDE * SIDE).rows()
            .get(SIDE * SIDE - 1).state());
    }

    @Test
    void aLightPlacedPastTheCapComesIntoPlayOnlyIfNearerThanTheFarthestKept() {
        square().forEach(light -> owner.group().add(light));
        settleAt(0);
        LightHandle near = owner.group().add(PointLight.at(0.25, 0, 0.25));
        LightHandle far = owner.group().add(PointLight.at(SIDE, 0, SIDE));
        settleAt(0);
        assertTrue(near.drawn());
        assertFalse(far.drawn());
        assertFalse(far.removed());
    }

    @Test
    void asTheCameraMovesTheNearestComeBack() {
        List<LightHandle> handles = new ArrayList<>();
        square().forEach(light -> handles.add(owner.group().add(light)));
        settleAt(0);
        LightHandle eastEdge = handles.get(SIDE - 1);
        assertFalse(eastEdge.drawn(), "a corner of the square is among the farthest");
        for (int tick = 0; tick < InPlay.CHOSEN_AGAIN_TICKS + 4; tick++) {
            registry.tick();
            frameFrom(SIDE / 2.0);
        }
        assertTrue(eastEdge.drawn(), "the camera moved to the square's east edge");
        assertFalse(handles.get(0).drawn(), "the far corner set aside instead");
    }

    @Test
    void aPosePuttingItsLightsNowhereSetsAsideOnlyThose() {
        LightGroup nowhere = owner.group().follow(TestEngine.NOWHERE);
        nowhere.add(PointLight.at(0, 0, 0));
        List<LightHandle> handles = new ArrayList<>();
        square().forEach(light -> handles.add(owner.group().add(light)));
        assertEquals(LightRegistry.MOST_LIGHTS_PER_OWNER, settleAt(0).size());
        assertFalse(nowhere.drawn(0));
        double nearestLeft = handles.stream().filter(handle -> !handle.drawn())
            .mapToDouble(handle -> distanceFromOrigin(handle.light())).min().orElse(0);
        double farthestDrawn = handles.stream().filter(LightHandle::drawn)
            .mapToDouble(handle -> distanceFromOrigin(handle.light())).max().orElse(0);
        assertTrue(farthestDrawn <= nearestLeft, farthestDrawn + " drawn, " + nearestLeft + " set aside");
    }

    @Test
    void anOwnerBackWithinWhatAFrameLooksAtHasEveryLightInPlayAtOnce() {
        LightGroup strip = owner.group();
        strip.set(square());
        settleAt(0);
        int kept = LightRegistry.MOST_LIGHTS_PER_OWNER - 1;
        strip.set(square().subList(0, kept));
        LightHandle far = owner.group().add(PointLight.at(SIDE, 0, SIDE));
        registry.tick();
        frameFrom(0);
        assertTrue(far.drawn(), "placed within the cap, so in play");
        assertTrue(IntStream.range(0, kept).allMatch(strip::drawn), "those set aside back without waiting");
    }

    @Test
    void lightsSetAsideMayBeRemovedLeasedOutOrDroppedByASet() {
        LightGroup lamps = owner.group();
        List<LightHandle> handles = new ArrayList<>();
        square().forEach(light -> handles.add(lamps.add(light)));
        LightGroup strip = owner.group();
        strip.set(square());
        LightGroup leased = owner.group().lease(LEASE_TICKS);
        leased.set(square());
        settleAt(0);
        LightHandle aside = handles.stream().filter(handle -> !handle.drawn()).findFirst().orElseThrow();
        LightHandle playing = handles.stream().filter(LightHandle::drawn).findFirst().orElseThrow();
        aside.remove();
        playing.remove();
        strip.set(square().subList(0, STRIP_KEPT));
        List<? extends DrawnLight> drawn = List.of();
        for (int tick = 0; tick < LEASE_TICKS + InPlay.CHOSEN_AGAIN_TICKS; tick++) {
            registry.tick();
            drawn = frameFrom(0);
        }
        int left = SIDE * SIDE - 2 + STRIP_KEPT;
        assertTrue(aside.removed() && playing.removed());
        assertFalse(leased.drawn(0), "its lease ran out");
        assertEquals(left, registry.count());
        assertEquals(LightRegistry.MOST_LIGHTS_PER_OWNER, drawn.size());
        long setAside = Inspection.lights(registry, null, left).rows().stream()
            .filter(row -> row.state() == LightState.SET_ASIDE).count();
        assertEquals(left - LightRegistry.MOST_LIGHTS_PER_OWNER, setAside);
    }

    @Test
    void aGroupWhoseLightsAreAllSetAsideIsAskedItsPoseOnlyAsTheyAreChosenAgain() {
        square().forEach(light -> owner.group().add(light));
        FarPose pose = new FarPose();
        LightGroup posed = owner.group().follow(pose);
        posed.add(PointLight.at(0, 0, 0));
        int frames = InPlay.CHOSEN_AGAIN_TICKS * 3;
        for (int frame = 0; frame < frames; frame++) {
            registry.tick();
            frameFrom(0);
        }
        assertFalse(posed.drawn(0));
        assertTrue(pose.asked <= frames / InPlay.CHOSEN_AGAIN_TICKS + 1, "asked " + pose.asked + " times");
    }

    /** A pose twice the square's side east of it, counting how often it is asked. */
    private static final class FarPose implements PoseSource {
        int asked;

        @Override
        public boolean pose(float partialTick, Matrix4d localToWorld) {
            asked++;
            localToWorld.translation(SIDE * 2, 0, 0);
            return true;
        }
    }

    @Test
    void theNearestFoundByQuickselectAreTheNearestASortFinds() {
        Random random = new Random(7);
        for (int round = 0; round < 200; round++) {
            int count = 1 + random.nextInt(300);
            double[] values = new double[count];
            for (int at = 0; at < count; at++) {
                values[at] = sample(round, at, random);
            }
            int k = random.nextInt(count);
            double[] sorted = values.clone();
            Arrays.sort(sorted);
            assertEquals(sorted[k], InPlay.kthSmallest(values.clone(), count, k), 0);
        }
    }

    /** The value at a place of a round's values: all alike, rising, few told apart, or many. */
    private static double sample(int round, int at, Random random) {
        return switch (round % 4) {
            case 0 -> 7;
            case 1 -> at;
            case 2 -> random.nextInt(10);
            default -> random.nextInt(100_000);
        };
    }

    @Test
    void theBlockLightsPlaceFewerThanAFrameLooksAt() {
        assertTrue(BlockLightSections.MOST_PLACED <= LightRegistry.MOST_LIGHTS_PER_OWNER);
    }

    @Test
    void pastTheMostKeptALightIsNotPlacedAndOtherOwnersAreUnaffected() {
        List<LightHandle> placed = fill(owner.group());
        assertTrue(placed.stream().noneMatch(LightHandle::removed));
        assertTrue(owner.group().add(PointLight.at(-1, 0, 0)).removed());
        assertFalse(LuminelApi.owner("another-mod").group().add(PointLight.at(-1, 0, 0)).removed());
        assertEquals(LightRegistry.MOST_KEPT_PER_OWNER + 1, registry.count());
        assertEquals(1, Inspection.owners(registry).get(0).refused());
    }

    @Test
    void removingALightGivesItsPlaceBack() {
        List<LightHandle> placed = fill(owner.group());
        placed.get(0).remove();
        assertFalse(owner.group().add(PointLight.at(-1, 0, 0)).removed());
        assertTrue(owner.group().add(PointLight.at(-2, 0, 0)).removed());
    }

    @Test
    void aGroupsLightsGivenAtOnceArePlacedUpToTheMostKeptAndDroppingThemGivesTheirPlacesBack() {
        LightGroup strip = owner.group();
        strip.set(row(LightRegistry.MOST_KEPT_PER_OWNER + 10));
        assertEquals(LightRegistry.MOST_KEPT_PER_OWNER, registry.count());
        strip.set(row(10));
        assertFalse(owner.group().add(PointLight.at(-1, 0, 0)).removed());
    }

    @Test
    void clearingGivesTheOwnerItsRoomBack() {
        LightGroup many = owner.group();
        fill(many);
        many.clear();
        assertFalse(owner.group().add(PointLight.at(-1, 0, 0)).removed());
        fill(many);
        owner.clear();
        assertFalse(owner.group().add(PointLight.at(-1, 0, 0)).removed());
    }

    /** A few client ticks, each with a frame seen from that place on the x axis, so that fades finish; the last's. */
    private List<? extends DrawnLight> settleAt(double x) {
        List<? extends DrawnLight> drawn = List.of();
        for (int tick = 0; tick < 4; tick++) {
            registry.tick();
            drawn = frameFrom(x);
        }
        return drawn;
    }

    /** The frame's lights for a roomy backend, seen from a place on the x axis, every light shown. */
    private List<? extends DrawnLight> frameFrom(double x) {
        List<? extends DrawnLight> drawn = registry.frame(new Viewpoint(x, 0, 0, 0F, VIEW_DISTANCE, Sight.EVERYTHING),
            ROOMY_BACKEND, LightKind.all());
        registry.noteShown(light -> true);
        return drawn;
    }

    /** Lights a block apart on a square round the origin, row by row from its north-west corner. */
    private static List<Light> square() {
        List<Light> lights = new ArrayList<>();
        for (int at = 0; at < SIDE * SIDE; at++) {
            lights.add(PointLight.at(at % SIDE - SIDE / 2.0 + 0.5, 0, at / SIDE - SIDE / 2.0 + 0.5));
        }
        return lights;
    }

    private static double distanceFromOrigin(Light light) {
        PointLight point = (PointLight) light;
        return Math.hypot(point.x(), point.z());
    }

    /** Places as many lights in the group as the owner may keep, and gives their handles. */
    private static List<LightHandle> fill(LightGroup group) {
        List<LightHandle> handles = new ArrayList<>();
        row(LightRegistry.MOST_KEPT_PER_OWNER).forEach(light -> handles.add(group.add(light)));
        return handles;
    }

    /** That many lights in a row along x. */
    private static List<Light> row(int count) {
        List<Light> lights = new ArrayList<>();
        for (int light = 0; light < count; light++) {
            lights.add(PointLight.at(light, 0, 0));
        }
        return lights;
    }
}
