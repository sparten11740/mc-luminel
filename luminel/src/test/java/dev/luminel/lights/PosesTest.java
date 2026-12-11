package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Groups that follow a pose: lights given in a moving thing's coordinates, placed by its pose at each frame's partial
 * tick, facings turned with it; a pose that hides its group or throws fades its lights out, a group leaving its pose
 * is back in world coordinates, and no pose is asked while nothing draws.
 */
class PosesTest {
    /** How close two coordinates must be to count as the same, in blocks. */
    private static final double CLOSE = 1e-9;
    /** Where the tests' ship is in the world, as far out as a Sable plot. */
    private static final double SHIP_X = 2.0e7;

    private LightRegistry registry;
    private HandleLightGroup ship;
    /** The partial ticks the ship's pose was asked at. */
    private final List<Float> asked = new ArrayList<>();
    /** Whether the ship's pose shows it. */
    private boolean shown = true;
    /** Whether the ship's pose throws, as a pose with a bug would. */
    private boolean failing;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        ship = LuminelApi.owner("mymod").newHandleGroup();
    }

    @Test
    void aFollowedGroupsLightsArePlacedByItsPoseAtTheFramesPartialTick() {
        ship.follow(this::farOut);
        ship.add(SegmentLight.between(1, 2, 3, 5, 2, 3));
        DrawnLight drawn = registry.frame(new Viewpoint(SHIP_X, 64, 0, 0.25F, TestEngine.VIEW_DISTANCE,
            Sight.EVERYTHING), 8, LightKind.all()).get(0);
        assertEquals(List.of(0.25F), asked);
        assertEquals(SHIP_X + 1, drawn.x1(), CLOSE);
        assertEquals(66, drawn.y1(), CLOSE);
        assertEquals(SHIP_X + 5, drawn.x2(), CLOSE);
    }

    @Test
    void noPoseIsAskedWhileNothingDraws() {
        ship.follow(this::farOut);
        ship.add(SegmentLight.between(1, 2, 3, 5, 2, 3));
        TestEngine.frame(registry, 0, 0F);
        assertEquals(List.of(), asked, "a backend taking no light, as none takes none");
        TestEngine.frame(registry, 8, 0.5F);
        assertEquals(List.of(0.5F), asked);
    }

    @Test
    void aPoseTurnsAFacingWithItsLights() {
        ship.follow(this::turnedAQuarter);
        ship.add(PointLight.at(4, 0, 0).facing(1, 0, 0));
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        assertEquals(-4, drawn.z1(), CLOSE);
        assertEquals(0, drawn.facingX(), CLOSE);
        assertEquals(-1, drawn.facingZ(), CLOSE);
    }

    @Test
    void aPoseThatHidesItsGroupFadesItsLightsOut() {
        ship.follow(this::shownOrHidden);
        ship.add(PointLight.at(1, 0, 0));
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        shown = false;
        assertEquals(2F / 3, TestEngine.tickAndFrame(registry, 8).get(0).fade(), 1e-5F);
        TestEngine.tickAndFrame(registry, 8);
        assertTrue(TestEngine.tickAndFrame(registry, 8).isEmpty());
    }

    @Test
    void aGroupNoLongerFollowingIsBackInWorldCoordinates() {
        ship.follow(this::farOut);
        ship.add(PointLight.at(1, 0, 0));
        registry.frame(new Viewpoint(SHIP_X, 64, 0, 0F, TestEngine.VIEW_DISTANCE, Sight.EVERYTHING), 8,
            LightKind.all());
        ship.follow(null);
        assertEquals(1, TestEngine.frame(registry, 8, 0F).get(0).x1(), CLOSE);
    }

    @Test
    void aPoseThatThrowsHidesItsGroupAndTheOthersStillDraw() {
        HandleLightGroup lamps = LuminelApi.owner("lamps").newHandleGroup();
        lamps.add(PointLight.at(2, 0, 0));
        ship.follow(this::failingOrShown);
        ship.add(PointLight.at(1, 0, 0));
        failing = true;
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 8, 0F);
        assertEquals(1, drawn.size());
        assertEquals(2, drawn.get(0).x1(), CLOSE);
    }

    @Test
    void aPoseThrowingACheckedExceptionAsKotlinsCodeMayHidesItsGroupToo() {
        HandleLightGroup lamps = LuminelApi.owner("lamps").newHandleGroup();
        lamps.add(PointLight.at(2, 0, 0));
        ship.follow((partialTick, localToWorld) -> {
            throw CheckedMistake.thrown();
        });
        ship.add(PointLight.at(1, 0, 0));
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 8, 0F);
        assertEquals(1, drawn.size());
        assertEquals(2, drawn.get(0).x1(), CLOSE);
    }

    @Test
    void aPoseThatStartsThrowingFadesItsLightsOutAndOneThatStopsShowsThemAgain() {
        ship.follow(this::failingOrShown);
        ship.add(PointLight.at(1, 0, 0));
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, 8);
        }
        failing = true;
        assertEquals(2F / 3, TestEngine.tickAndFrame(registry, 8).get(0).fade(), 1e-5F);
        TestEngine.tickAndFrame(registry, 8);
        assertTrue(TestEngine.tickAndFrame(registry, 8).isEmpty());
        failing = false;
        assertEquals(1, TestEngine.tickAndFrame(registry, 8).size());
    }

    /** The ship as far out as a Sable plot, noting the partial tick it is asked at. */
    private boolean farOut(float partialTick, Matrix4d localToWorld) {
        asked.add(partialTick);
        localToWorld.translate(SHIP_X, 64, 0);
        return true;
    }

    /** The ship turned a quarter about the vertical, at the origin. */
    private boolean turnedAQuarter(float partialTick, Matrix4d localToWorld) {
        localToWorld.rotateY(Math.PI / 2);
        return true;
    }

    /** The ship where it is put, shown or hidden as the test says. */
    private boolean shownOrHidden(float partialTick, Matrix4d localToWorld) {
        return shown;
    }

    /** The ship where it is put and shown, or a pose broken by a bug in its mod, as the test says. */
    private boolean failingOrShown(float partialTick, Matrix4d localToWorld) {
        if (failing) {
            throw new IllegalStateException("the ship's pose is broken");
        }
        return true;
    }
}
