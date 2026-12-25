package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SpotLight;
import dev.luminel.api.SpotMask;
import java.util.List;
import org.joml.Matrix4d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Where the top of a mask's image points as a light is drawn: square to its aim, and turned with it by a pose. */
class MaskUpTest {
    private static final double CLOSE = 1e-6;
    private static final SpotMask MASK = SpotMask.of("mymod:bat.png");

    private LightRegistry registry;
    private HandleLightGroup group;

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
        group = LuminelApi.owner("mymod").newHandleGroup();
    }

    private void assertUp(SpotLight light, double x, double y, double z, String what) {
        LightHandle handle = group.add(light);
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        assertEquals(x, drawn.maskUpX(), CLOSE, what);
        assertEquals(y, drawn.maskUpY(), CLOSE, what);
        assertEquals(z, drawn.maskUpZ(), CLOSE, what);
        handle.remove();
        freshRegistry();
    }

    private static SpotLight aimed(double x, double y, double z) {
        return SpotLight.at(0, 0, 0).aim(x, y, z).mask(MASK);
    }

    @Test
    void theUpIsSquaredToTheAim() {
        assertUp(aimed(0, 0, -1), 0, 1, 0, "level");
        assertUp(aimed(1, -1, 0), Math.sqrt(0.5), Math.sqrt(0.5), 0, "aimed down at a slant");
        assertUp(aimed(0, 0, -1).mask(MASK.up(3, 0, 5)), 1, 0, 0, "only its part across the aim counts");
    }

    @Test
    void anUpAlongTheAimLiesAsAPlayerFacingNorthSeesIt() {
        assertUp(aimed(0, -1, 0), 0, 0, -1, "aimed down, its top north");
        assertUp(aimed(0, 1, 0), 0, 0, 1, "aimed up, its top south");
        assertUp(aimed(1e-5, -1, 0), 0, 0, -1, "nearly down too");
        assertUp(aimed(1e-3, -1, 0), 1, 1e-3, 0, "but not a twentieth of a degree off");
        assertUp(aimed(0, 0, -1).mask(MASK.up(0, 0, 1)), 0, 1, 0, "aimed level, its top up");
    }

    @Test
    void aPoseTurnsTheUpAndWhatItFallsBackTo() {
        group.follow(MaskUpTest::turnedAQuarter);
        assertUp(aimed(0, -1, 0), -1, 0, 0, "north turned west, on a floor below a turning lamp");
        group.follow(MaskUpTest::turnedAQuarter);
        assertUp(aimed(0, 0, -1).mask(MASK.up(1, 1, 0)), 0, Math.sqrt(0.5), -Math.sqrt(0.5), "with the aim");
        group.follow(MaskUpTest::stretched);
        assertUp(aimed(0, -1, -1), 0, 3 / Math.sqrt(10), 1 / Math.sqrt(10),
            "square and of unit length after a pose stretching the light");
    }

    private static boolean turnedAQuarter(float partialTick, Matrix4d localToWorld) {
        localToWorld.rotationY(Math.toRadians(90));
        return true;
    }

    private static boolean stretched(float partialTick, Matrix4d localToWorld) {
        localToWorld.rotationX(Math.toRadians(90)).scale(1, 3, 1);
        return true;
    }

    @Test
    void aMaskSpansTheConeUnlessGivenAnAngle() {
        group.add(aimed(0, 0, -1).cone(20, 42));
        group.add(aimed(0, 0, -1).cone(0, 0));
        group.add(aimed(0, 0, -1).cone(20, 42).mask(MASK.angle(12)));
        assertEquals(List.of(42F, 1F, 12F), TestEngine.frame(registry, 8, 0F).stream()
            .map(light -> light.mask().angle().orElseThrow()).toList());
    }

    @Test
    void aLightSetWithoutItsMaskLosesIt() {
        LightHandle lamp = group.add(aimed(0, 0, -1));
        assertNotNull(TestEngine.frame(registry, 8, 0F).get(0).mask());
        lamp.set(SpotLight.at(0, 0, 0));
        assertNull(TestEngine.frame(registry, 8, 0F).get(0).mask());
    }
}
