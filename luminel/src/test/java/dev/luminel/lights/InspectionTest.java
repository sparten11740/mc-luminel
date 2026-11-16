package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SpotLight;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What the debugging commands say of each light and owner: drawn or fading in, and otherwise the one reason it was not
 * drawn (past the backend's cap, in sight or not, waiting for its first shadow volume, a kind the backend does not
 * draw, beyond reach, nothing drawing, taken away and fading out), nearest the camera first; and each owner's lights
 * placed, drawn, waiting, set aside past its cap and leased out, its groups numbered in the order made.
 */
class InspectionTest {
    private LightRegistry registry;
    private LightOwner owner;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        owner = LuminelApi.owner("mymod");
    }

    @Test
    void aLightFadesInThenIsDrawn() {
        owner.group().add(PointLight.at(1, 0, 0));
        TestEngine.tickAndFrame(registry, 8);
        assertEquals(LightState.FADING_IN, only().state());
        settle(8);
        assertEquals(LightState.DRAWN, only().state());
    }

    @Test
    void theLightsBelowTheCapSayItWhetherInSightOrNot() {
        LightGroup group = owner.group();
        group.add(PointLight.at(1, 0, 0));
        group.add(PointLight.at(2, 0, 0));
        group.add(PointLight.at(30, 0, 0).colour(0x010101));
        settle(2);
        assertEquals(List.of(LightState.DRAWN, LightState.DRAWN, LightState.PAST_CAP), states());
        TestEngine.frame(registry, 2, 0F, (minX, minY, minZ, maxX, maxY, maxZ) -> maxX < 20);
        assertEquals(LightState.OUT_OF_SIGHT_PAST_CAP, states().get(2));
    }

    @Test
    void aLightHeldBackForItsShadowsIsWaiting() {
        owner.group().add(PointLight.at(1, 0, 0));
        registry.frame(new Viewpoint(0, 0, 0, 0F, TestEngine.VIEW_DISTANCE, Sight.EVERYTHING), 8, LightKind.all());
        registry.noteShown(light -> false);
        assertEquals(LightState.WAITING_FOR_SHADOWS, only().state());
    }

    @Test
    void aSpotLightUnderABackendDrawingNoConesIsAKindNotDrawn() {
        owner.group().add(SpotLight.at(1, 0, 0));
        TestEngine.frame(registry, 8, TestEngine.STRETCHES);
        assertEquals(LightState.KIND_NOT_DRAWN, only().state());
    }

    @Test
    void aLightBeyondTheViewDistanceAndItsReachIsOutOfReach() {
        owner.group().add(PointLight.at(TestEngine.VIEW_DISTANCE + 10, 0, 0).reach(4));
        settle(8);
        assertEquals(LightState.OUT_OF_REACH, only().state());
    }

    @Test
    void underNoBackendNothingDraws() {
        owner.group().add(PointLight.at(1, 0, 0));
        settle(0);
        assertEquals(LightState.NOTHING_DRAWS, only().state());
    }

    @Test
    void aLightTakenAwayWhileDrawnFadesOutListed() {
        LightHandle handle = owner.group().add(PointLight.at(1, 0, 0));
        settle(8);
        handle.remove();
        TestEngine.tickAndFrame(registry, 8);
        Inspection.LightRow row = only();
        assertEquals(LightState.TAKEN_AWAY, row.state());
        assertTrue(row.light().fade() > 0F && row.light().fade() < 1F);
    }

    @Test
    void theNearestComeFirstAndTheListingCountsThemAll() {
        LightGroup group = owner.group();
        group.add(PointLight.at(5, 0, 0));
        group.add(PointLight.at(-2, 0, 0));
        group.add(PointLight.at(0, 3, 0));
        LuminelApi.owner("another-mod").group().add(PointLight.at(1, 0, 0));
        settle(8);
        Inspection.Listing nearest = Inspection.lights(registry, "mymod", 2);
        assertEquals(3, nearest.total());
        assertEquals(List.of(2.0, 3.0), nearest.rows().stream().map(Inspection.LightRow::distance).toList());
        assertEquals(4, Inspection.lights(registry, null, 8).total());
    }

    @Test
    void anOwnerCountsItsLightsPlacedDrawnSetAsideAndLeasedOutAndNumbersItsGroups() {
        LightGroup leased = owner.group().lease(2);
        leased.add(PointLight.at(LightRegistry.MOST_LIGHTS_PER_OWNER + 10, 0, 0));
        LightGroup many = owner.group();
        List<Light> lights = new ArrayList<>();
        for (int light = 0; light < LightRegistry.MOST_LIGHTS_PER_OWNER + 3; light++) {
            lights.add(PointLight.at(light + 2, 0, 0));
        }
        many.set(lights);
        settle(4);
        Inspection.OwnerRow row = Inspection.owners(registry).get(0);
        assertEquals(LightRegistry.MOST_LIGHTS_PER_OWNER + 3, row.placed());
        assertEquals(4, row.drawn());
        assertEquals(3, row.setAside());
        assertEquals(0, row.refused());
        assertEquals(1, row.leasedOut());
        assertEquals(2, Inspection.lights(registry, null, 1).rows().get(0).group());
    }

    /** A few ticks, each with a frame, for a backend taking {@code maxLights}, so fades finish. */
    private void settle(int maxLights) {
        for (int tick = 0; tick < 4; tick++) {
            TestEngine.tickAndFrame(registry, maxLights);
        }
    }

    private Inspection.LightRow only() {
        List<Inspection.LightRow> rows = Inspection.lights(registry, null, 8).rows();
        assertEquals(1, rows.size());
        return rows.get(0);
    }

    private List<LightState> states() {
        return Inspection.lights(registry, null, 8).rows().stream().map(Inspection.LightRow::state).toList();
    }
}
