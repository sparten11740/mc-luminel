package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Handles and the ways lights are taken away: a handle stays live until its light is removed, its group or owner is
 * cleared or its level is left, and a removed handle does nothing more. Groups and owners go on being usable, and a
 * group's lights reach the backend with the shadows it asks for, on unless it says otherwise.
 */
class LightHandlesTest {
    private LightRegistry registry;
    private LightOwner owner;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        owner = LuminelApi.owner("mymod");
    }

    @Test
    void aPlacedLightsHandleIsLiveAndItsLightIsDrawn() {
        LightHandle lamp = owner.newHandleGroup().add(PointLight.at(1, 2, 3));
        assertFalse(lamp.removed());
        assertEquals(1, registry.count());
        assertEquals(1, TestEngine.frame(registry, 8, 0F).size());
    }

    @Test
    void aGroupsLightsCastShadowsUnlessItSaysOtherwise() {
        HandleLightGroup shadowed = owner.newHandleGroup();
        HandleLightGroup through = owner.newHandleGroup().shadows(false);
        shadowed.add(PointLight.at(1, 2, 3));
        through.add(PointLight.at(4, 5, 6));
        List<? extends DrawnLight> drawn = TestEngine.frame(registry, 8, 0F);
        assertTrue(drawn.stream().filter(light -> light.x1() == 1).findFirst().orElseThrow().shadows());
        assertFalse(drawn.stream().filter(light -> light.x1() == 4).findFirst().orElseThrow().shadows());
        through.shadows(true);
        assertTrue(TestEngine.frame(registry, 8, 0F).stream().allMatch(DrawnLight::shadows));
    }

    @Test
    void settingALightMovesWhatIsDrawn() {
        LightHandle lamp = owner.newHandleGroup().add(PointLight.at(1, 2, 3));
        lamp.set(PointLight.at(4, 5, 6));
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        assertEquals(4, drawn.x1());
        assertEquals(6, drawn.z2());
    }

    @Test
    void aRemovedHandleStaysRemovedAndIgnoresWhatItIsGiven() {
        LightHandle lamp = owner.newHandleGroup().add(PointLight.at(1, 2, 3));
        lamp.remove();
        lamp.set(PointLight.at(4, 5, 6));
        lamp.remove();
        assertTrue(lamp.removed());
        assertEquals(0, registry.count());
    }

    @Test
    void clearingAGroupRemovesItsLightsAndNoOthers() {
        HandleLightGroup strips = owner.newHandleGroup();
        LightHandle strip = strips.add(PointLight.at(1, 2, 3));
        LightHandle lamp = owner.newHandleGroup().add(PointLight.at(4, 5, 6));
        strips.clear();
        assertTrue(strip.removed());
        assertFalse(lamp.removed());
    }

    @Test
    void clearingAnOwnerRemovesEveryLightOfItsGroupsAndNoOtherOwnersLights() {
        LightHandle strip = owner.newHandleGroup().add(PointLight.at(1, 2, 3));
        LightHandle lamp = owner.newHandleGroup().add(PointLight.at(4, 5, 6));
        LightHandle theirs = LuminelApi.owner("another-mod").newHandleGroup().add(PointLight.at(7, 8, 9));
        owner.clear();
        assertTrue(strip.removed());
        assertTrue(lamp.removed());
        assertFalse(theirs.removed());
    }

    @Test
    void theSameModIdGivesTheSameOwner() {
        assertEquals(owner, LuminelApi.owner("mymod"));
    }

    @Test
    void leavingALevelRemovesEveryLightAndItsGroupsGoOnBeingUsable() {
        HandleLightGroup strips = owner.newHandleGroup();
        LightHandle strip = strips.add(PointLight.at(1, 2, 3));
        LightHandle theirs = LuminelApi.owner("another-mod").newHandleGroup().add(PointLight.at(7, 8, 9));
        TestEngine.frame(registry, 8, 0F);
        registry.leaveLevel();
        assertTrue(strip.removed());
        assertTrue(theirs.removed());
        assertEquals(List.of(), TestEngine.frame(registry, 8, 0F));
        assertFalse(strips.add(PointLight.at(1, 2, 3)).removed());
    }

    @Test
    void aSegmentLightReachesTheBackendAsItsTwoEnds() {
        owner.newHandleGroup().add(SegmentLight.between(1, 2, 3, 9, 2, 3).facing(0, 0, 2));
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        assertEquals(List.of(1.0, 2.0, 3.0, 9.0, 2.0, 3.0),
            List.of(drawn.x1(), drawn.y1(), drawn.z1(), drawn.x2(), drawn.y2(), drawn.z2()));
        assertTrue(drawn.hasFacing());
        assertEquals(1, drawn.facingZ());
    }
}
