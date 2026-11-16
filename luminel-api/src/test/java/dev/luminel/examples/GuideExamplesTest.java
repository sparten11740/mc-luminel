package dev.luminel.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.Light;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.RecordingEngine;
import java.io.IOException;
import java.util.List;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The guide's Java examples (docs/guide.md), which mods copy: each is held verbatim in this package, outside the API's
 * own, so it compiles against the API's public types alone, and runs here against an engine that notes what it is
 * handed, as Luminel's would be once started. Each hands Luminel what the guide says it does, and each pose puts its
 * lights where the guide says, so an example that compiles but no longer does what its section teaches fails here.
 */
class GuideExamplesTest {
    /** The engine the API is started with, once for this class, as the API starts once in a JVM. */
    private static final RecordingEngine ENGINE = new RecordingEngine();
    /** How close two coordinates must be to count as the same, in blocks. */
    private static final double CLOSE = 1e-9;

    @BeforeAll
    static void startLuminel() {
        LuminelApi.start(ENGINE);
    }

    @BeforeEach
    void installedInTheClientsLevel() {
        LuminelCheck.clientStarted(true);
        Minecraft.getInstance().level = new Level();
        Minecraft.getInstance().player = null;
        ENGINE.handed.clear();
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
        assertEquals(List.of("lease 20", "set 1 lights", "set 1 lights"), ENGINE.handed);
        assertEquals(1F, lamp.haloStrength(), "the engine drew nothing, so the halo stays whole");
        lamp.setRemoved();
        assertEquals("clear group", ENGINE.handed.get(ENGINE.handed.size() - 1));
    }

    @Test
    void theNeonLampsLightStandsInForItsBlocksGameLight() {
        NeonLamp lamp = new NeonLamp();
        lamp.tick(new BlockPos(4, 64, -2), 0x60C8FF);
        lamp.removed();
        assertEquals(List.of("lease 20", "set 1 lights", "clear group"), ENGINE.handed);
        assertEquals(List.of(PointLight.at(4.5, 64.5, -1.5).colour(0x60C8FF).reach(12).standingIn(true)),
            ENGINE.lastSet, "the lamp's colour, reaching as far as its block's light level, standing in");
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
        assertEquals(List.of(), ENGINE.handed);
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
        assertEquals(List.of("lease 20", "set 2 lights", "set 1 lights"), ENGINE.handed);
        assertFalse(strip.drawn(0));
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
        assertEquals("priority HIGH", ENGINE.handed.get(0));
        assertTrue(ENGINE.handed.get(1).startsWith("follow "));
        assertEquals(List.of("lease 10", "set 1 lights"), ENGINE.handed.subList(2, 4));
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
    void aMuzzleFlashIsLitForTwoTicksAtTheMuzzle() {
        new MuzzleFlash().fired(1.5, 65.25, -3);
        assertEquals(List.of("priority HIGH",
            "flash 2 " + PointLight.at(1.5, 65.25, -3).colour(0xFFC46B).reach(12)), ENGINE.handed);
    }

    @Test
    void theBoltsGlowFollowsTheBoltWithoutShadows() {
        Entity bolt = new Entity();
        bolt.moveTo(0, 70, 0);
        bolt.moveTo(2, 70, 0);
        BoltGlow glow = new BoltGlow(bolt);
        glow.tick();
        assertTrue(ENGINE.handed.get(0).startsWith("follow "));
        assertEquals(List.of("lease 10", "shadows false", "set 1 lights"), ENGINE.handed.subList(1, 4));
        Matrix4d localToWorld = new Matrix4d();
        assertTrue(glow.pose(0.25F, localToWorld));
        assertClose(new Vector3d(0.5, 70, 0), localToWorld.transformPosition(new Vector3d()));
        bolt.remove();
        assertFalse(glow.pose(0.25F, localToWorld.identity()));
        glow.removed();
    }

    @Test
    void theBridgeLampsTurnWithTheBridgeBetweenItsTicks() {
        BridgeLamps lamps = new BridgeLamps(100, 64, 20);
        List<Light> deck = List.of(PointLight.at(4, 1, 0));
        lamps.tick(0, deck);
        lamps.tick(90, deck);
        Matrix4d localToWorld = new Matrix4d();
        assertTrue(lamps.pose(0.5F, localToWorld));
        double half = Math.sqrt(0.5);
        assertClose(new Vector3d(100 + 4 * half - half, 64 + 4 * half + half, 20),
            localToWorld.transformPosition(new Vector3d(4, 1, 0)));
        lamps.removed();
    }

    @Test
    void spotLightsAreNotTakenForDrawnWhereTheBackendDrawsOnlyPoints() {
        assertTrue(LuminelApi.drawing());
        assertFalse(ShaderPackCheck.spotsDrawn());
    }

    @Test
    void aFlareAskedForOnTheNetworkThreadIsLitOnTheClientsMainThread() throws InterruptedException {
        ServerLights flares = new ServerLights();
        Thread network = new Thread(() -> flares.received(8, 70, 8, 0xFF3030), "network");
        network.start();
        network.join();
        assertEquals(List.of(), ENGINE.handed);
        Minecraft.getInstance().runTasks();
        assertEquals(List.of("flash 100 " + PointLight.at(8, 70, 8).colour(0xFF3030).reach(16)), ENGINE.handed);
    }

    private static void assertClose(Vector3d expected, Vector3d actual) {
        assertEquals(expected.x, actual.x, CLOSE, "x of " + actual);
        assertEquals(expected.y, actual.y, CLOSE, "y of " + actual);
        assertEquals(expected.z, actual.z, CLOSE, "z of " + actual);
    }
}
