package dev.luminel.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LightOwner;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import dev.luminel.testkit.TestLuminel;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The guide's Java examples, held verbatim in this package so they compile against the public API alone, and the
 * lamps its prose describes, run against the test kit: each must still hand Luminel, and pose its lights, as its
 * section teaches.
 */
@Tag("startsApi")
class GuideExamplesTest {
    /** How close two coordinates must be to count as the same, in blocks. */
    private static final double CLOSE = 1e-9;
    /** The same for a corner stored as a float from the camera, in blocks. */
    private static final float CLOSE_FLOAT = 1e-5F;

    private final LightOwner mymod = LuminelApi.owner("mymod");
    /** The test kit the API is started with, reset before each test. */
    private TestLuminel luminel;

    @BeforeEach
    void installedInTheClientsLevel() {
        luminel = TestLuminel.start();
        LuminelCheck.clientStarted(true);
        Minecraft.getInstance().level = new Level();
        Minecraft.getInstance().player = null;
    }

    @Test
    void everyJavaExampleInTheGuideIsHeldHereVerbatim() throws IOException {
        List<String> examples = HeldExamples.in("luminel.guide");
        assertFalse(examples.isEmpty(), "the guide has Java examples");
        assertEquals(List.of(), HeldExamples.notHeld(examples), "not held verbatim in dev.luminel.examples");
    }

    @Test
    void luminelIsUsedOnlyWhereTheLoaderHasIt() {
        LuminelCheck.clientStarted(false);
        assertFalse(LuminelCheck.active);
        assertFalse(LuminelCheck.lightsIn(Minecraft.getInstance().level));
        LuminelCheck.clientStarted(true);
        assertTrue(LuminelCheck.active);
        assertTrue(LuminelCheck.lightsIn(Minecraft.getInstance().level));
    }

    @Test
    void theLampLightsFromItsClientTickInTheClientsLevelAndGoesWithItsBlockEntity() {
        LampBlockEntity lamp = new LampBlockEntity();
        lamp.place(Minecraft.getInstance().level, new BlockPos(4, 64, -2));
        assertEquals(1F, lamp.haloStrength());
        lamp.clientTick();
        lamp.clientTick();
        assertEquals(List.of("lease 20", "set 1 lights", "set 1 lights"), luminel.calls());
        assertEquals(List.of(PointLight.at(4.5, 64.5, -1.5).colour(0xFFAA33).reach(14)), luminel.lights(mymod));
        assertEquals(0F, lamp.haloStrength(), "Luminel draws the light whole, so the halo is gone");
        luminel.shown(0.25F);
        assertEquals(0.75F, lamp.haloStrength(), "the halo fades out as the light fades in");
        lamp.setRemoved();
        assertEquals(List.of(), luminel.lights(mymod));
    }

    @Test
    void theNeonLampsLightStandsInForItsBlocksGameLight() {
        NeonLamp lamp = new NeonLamp();
        lamp.tick(new BlockPos(4, 64, -2), 0x60C8FF);
        assertEquals(List.of(PointLight.at(4.5, 64.5, -1.5).colour(0x60C8FF).reach(12).standingIn(true)),
            luminel.lights(mymod), "the lamp's colour, reaching as far as its block's light level, standing in");
        lamp.removed();
        assertEquals(List.of("lease 20", "set 1 lights", "clear group"), luminel.calls());
    }

    @Test
    void aLampInACopyOfTheWorldOrWithoutLuminelLightsNothingAndKeepsItsHalo() {
        LampBlockEntity copy = new LampBlockEntity();
        copy.place(new Level(), new BlockPos(4, 64, -2));
        copy.clientTick();
        copy.setRemoved();
        LuminelCheck.clientStarted(false);
        LampBlockEntity withoutLuminel = new LampBlockEntity();
        withoutLuminel.place(Minecraft.getInstance().level, new BlockPos(4, 64, -2));
        withoutLuminel.clientTick();
        withoutLuminel.setRemoved();
        assertEquals(List.of(), luminel.calls());
        assertEquals(1F, copy.haloStrength());
        assertEquals(1F, withoutLuminel.haloStrength());
    }

    @Test
    void theStripSetsOneLightARunEachTickAndAsksByPlace() {
        LuminelStrip strip = new LuminelStrip();
        List<LuminelStrip.Run> runs = List.of(new LuminelStrip.Run(0, 65, 0, 4, 65, 0, 0xFF2010, 1F),
            new LuminelStrip.Run(4, 65, 0, 4, 65, 6, 0xFF2010, 0.5F));
        strip.tick(runs, 0, -1, 0);
        strip.tick(runs.subList(0, 1), 0, -1, 0);
        assertEquals(List.of("lease 20", "set 2 lights", "set 1 lights"), luminel.calls());
        assertTrue(strip.drawn(0));
        assertFalse(strip.drawn(1), "the second run is gone");
        strip.removed();
    }

    @Test
    void theFlashlightIsAtThePlayersEyesAimedTheWayTheyLook() {
        Entity player = new Entity();
        player.moveTo(10, 64, -20);
        player.moveTo(12, 64, -16);
        player.turnTo(90, 30);
        Minecraft.getInstance().player = player;
        Flashlight flashlight = new Flashlight();
        flashlight.tick();
        assertEquals(List.of("priority HIGH, follow " + flashlight + ", lease 10", "set 1 lights"), luminel.calls());
        Matrix4d localToWorld = new Matrix4d();
        assertTrue(flashlight.pose(0.5F, localToWorld));
        assertClose(new Vector3d(11, 64.0 + player.getEyeHeight(), -18),
            localToWorld.transformPosition(new Vector3d()));
        double down = Math.toRadians(30);
        assertClose(new Vector3d(-Math.cos(down), -Math.sin(down), 0),
            localToWorld.transformDirection(new Vector3d(0, 0, 1)));
        Minecraft.getInstance().player = null;
        assertFalse(flashlight.pose(0.5F, localToWorld.identity()));
        flashlight.off();
    }

    @Test
    void theContraptionLampFollowsItsContraptionFromCreatesClientTick() {
        MovementContext context = new MovementContext();
        context.world = Minecraft.getInstance().level;
        context.localPos = new BlockPos(3, 0, 0);
        context.contraption = new Contraption();
        context.contraption.entity = new AbstractContraptionEntity();
        context.contraption.entity.moveTo(10, 64, -20);
        context.contraption.entity.moveTo(12, 64, -20);
        context.contraption.entity.turned = 90;
        ContraptionLamp.tick(context);
        ContraptionLamp.tick(context);
        PoseSource lamp = (PoseSource) context.temporaryData;
        assertEquals(List.of("follow " + lamp + ", lease 20", "set 1 lights", "set 1 lights"), luminel.calls());
        assertEquals(List.of(PointLight.at(3.5, 0.5, 0.5).colour(0xFFAA33).reach(14)), luminel.lights(mymod));
        Matrix4d localToWorld = new Matrix4d();
        assertTrue(lamp.pose(0.5F, localToWorld));
        Vector3d lit = localToWorld.transformPosition(new Vector3d(3.5, 0.5, 0.5));
        assertEquals(11.5, lit.x, 1e-5, "x of " + lit);
        assertEquals(64.5, lit.y, 1e-5, "y of " + lit);
        assertEquals(-22.5, lit.z, 1e-5, "z of " + lit);
        context.contraption.entity.remove();
        assertFalse(lamp.pose(0.5F, localToWorld.identity()));
    }

    @Test
    void aContraptionLampBehindTheCheckLightsNothingOnTheServerOrInACopyOfTheWorld() {
        MovementContext context = new MovementContext();
        context.world = new Level();
        if (LuminelCheck.lightsIn(context.world)) {
            ContraptionLamp.tick(context);
        }
        assertEquals(List.of(), luminel.calls());
    }

    @Test
    void theHalosAreDrawnOverLuminelsLightOrInTheModsOwnPassNeverBoth() {
        LuminelHalos.register(quads -> LuminelHalos.floor(quads, 4.5, 64.002, -1.5, 0xFFAA33, 0.5F));
        assertEquals(List.of("after lights"), luminel.calls());
        assertFalse(LuminelHalos.drawnInOwnPass());
        LitFrame frame = new LitFrame(new Matrix4f(), 4, 64, -2, 0.5F);
        luminel.callAfterLights(frame);
        assertEquals(4, frame.additiveQuads().size(), "a strip each side of the lamp");
        luminel.status(LuminelApi.status().afterLights(false));
        assertTrue(LuminelHalos.drawnInOwnPass(), "Luminel does not call, so the mod's own hook draws");
        LitFrame uncalled = new LitFrame(new Matrix4f(), 4, 64, -2, 0.5F);
        luminel.callAfterLights(uncalled);
        assertEquals(0, uncalled.quads().size());
    }

    @Test
    void halosThatThrowAreDrawnInTheModsOwnPassFromThenOn() {
        LuminelHalos.register(quads -> {
            throw new IllegalStateException("a mod's mistake");
        });
        assertFalse(LuminelHalos.drawnInOwnPass());
        assertThrows(IllegalStateException.class,
            () -> luminel.callAfterLights(new LitFrame(new Matrix4f(), 4, 64, -2, 0.5F)));
        assertTrue(LuminelHalos.drawnInOwnPass(), "Luminel no longer calls, so the mod's own hook draws");
    }

    @Test
    void aHaloIsFullByItsLampAndGoneAtItsEdge() {
        LitFrame frame = new LitFrame(new Matrix4f(), 4, 64, -2, 0F);
        LuminelHalos.floor(frame.additiveQuads(), 4.5, 64.5, -1.5, 0xFFAA33, 0.5F);
        ByteBuffer corners = frame.additiveQuads().corners();
        assertEquals(0F, corners.getFloat(0), "the first corner half a block north-west of the lamp, from the camera");
        assertEquals(0.5F, corners.getFloat(4));
        assertEquals(0F, corners.getFloat(8));
        assertEquals(48, corners.get(12), "red times alpha 96 at half strength");
        assertEquals(0, corners.get(15), "added, not blended");
        assertEquals(-1F, corners.getFloat(3 * 16), "the fourth corner at the halo's edge");
        assertEquals(0, corners.getInt(3 * 16 + 12), "and clear there");
    }

    @Test
    void aHaloIsDrawnWholeOrNotAtAll() {
        LitFrame frame = new LitFrame(new Matrix4f(), 4, 64, -2, 0F);
        fill(frame.quads(), LitQuads.max() - 3);
        LuminelHalos.floor(frame.quads(), 4.5, 64.5, -1.5, 0xFFAA33, 0.5F);
        assertEquals(LitQuads.max() - 3, frame.quads().size(), "no room for its four strips");
    }

    @Test
    void aPlacementPreviewDrawsTheFacesTheCameraSeesWholeOrNotAtAll() {
        LitFrame frame = new LitFrame(new Matrix4f(), 0, 70, 0, 0F);
        PlacementPreview.draw(frame, new BlockPos(4, 64, -2), 0x6033AAFF);
        ByteBuffer corners = frame.overlayQuads().corners();
        assertEquals(3 * 4 * 16, corners.remaining(), "three faces, as overlay quads");
        assertEquals(3.998F, corners.getFloat(0), CLOSE_FLOAT, "the west face first, as the camera lies west");
        assertEquals(-4.998F, corners.getFloat(4 * 16 + 4), CLOSE_FLOAT, "then the top, as the camera lies above");
        assertEquals(-0.998F, corners.getFloat(8 * 16 + 8), CLOSE_FLOAT, "then the south face, the camera south");
        LitFrame full = new LitFrame(new Matrix4f(), 0, 70, 0, 0F);
        fill(full.quads(), LitQuads.max() - 2);
        PlacementPreview.draw(full, new BlockPos(4, 64, -2), 0x6033AAFF);
        assertEquals(0, full.overlayQuads().corners().remaining(), "no room for all three faces, so none");
    }

    /** That many quads, each a square on the ground. */
    private static void fill(LitQuads quads, int count) {
        for (int quad = 0; quad < count; quad++) {
            quads.corner(0, 0, 0, 0xFFFFFFFF);
            quads.corner(0, 0, 1, 0xFFFFFFFF);
            quads.corner(1, 0, 1, 0xFFFFFFFF);
            quads.corner(1, 0, 0, 0xFFFFFFFF);
        }
    }

    private static void assertClose(Vector3d expected, Vector3d actual) {
        assertEquals(expected.x, actual.x, CLOSE, "x of " + actual);
        assertEquals(expected.y, actual.y, CLOSE, "y of " + actual);
        assertEquals(expected.z, actual.z, CLOSE, "z of " + actual);
    }
}
