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
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The cap on one owner's lights: up to it every light is placed, past it a light is not, its handle coming back
 * removed and nothing thrown, while other owners place theirs as before; a group's lights given at once are placed up
 * to it, and lights taken away, one by one, by a group's set or by clearing, give the owner its room back.
 */
class OwnerCapTest {
    private LightRegistry registry;
    private LightOwner owner;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        owner = LuminelApi.owner("mymod");
    }

    @Test
    void pastTheCapALightIsNotPlacedAndOtherOwnersAreUnaffected() {
        List<LightHandle> placed = fill(owner.group());
        assertTrue(placed.stream().noneMatch(LightHandle::removed));
        assertTrue(owner.group().add(PointLight.at(-1, 0, 0)).removed());
        assertFalse(LuminelApi.owner("another-mod").group().add(PointLight.at(-1, 0, 0)).removed());
        assertEquals(LightRegistry.MOST_LIGHTS_PER_OWNER + 1, registry.count());
    }

    @Test
    void removingALightGivesItsPlaceBack() {
        List<LightHandle> placed = fill(owner.group());
        placed.get(0).remove();
        assertFalse(owner.group().add(PointLight.at(-1, 0, 0)).removed());
        assertTrue(owner.group().add(PointLight.at(-2, 0, 0)).removed());
    }

    @Test
    void aGroupsLightsGivenAtOnceArePlacedUpToTheCapAndDroppingThemGivesTheirPlacesBack() {
        LightGroup strip = owner.group();
        strip.set(lights(LightRegistry.MOST_LIGHTS_PER_OWNER + 10));
        assertEquals(LightRegistry.MOST_LIGHTS_PER_OWNER, registry.count());
        strip.set(lights(10));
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

    /** Places as many lights in the group as the owner may have, and gives their handles. */
    private static List<LightHandle> fill(LightGroup group) {
        List<LightHandle> handles = new ArrayList<>();
        lights(LightRegistry.MOST_LIGHTS_PER_OWNER).forEach(light -> handles.add(group.add(light)));
        return handles;
    }

    /** That many lights in a row along x. */
    private static List<Light> lights(int count) {
        List<Light> lights = new ArrayList<>();
        for (int light = 0; light < count; light++) {
            lights.add(PointLight.at(light, 0, 0));
        }
        return lights;
    }
}
