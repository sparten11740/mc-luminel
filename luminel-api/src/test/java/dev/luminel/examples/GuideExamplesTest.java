package dev.luminel.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import dev.luminel.api.SegmentLight;
import dev.luminel.testkit.TestLuminel.Corner;
import dev.luminel.testkit.TestLuminel;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
    /** The neon sign's failing tube while it is out, and the game times its tests run through. */
    private static final float DROPPED_OUT = 0.15F;
    private static final int SIGN_TICKS = 2000;

    private final LightOwner mymod = LuminelApi.owner("mymod");
    /** The test kit the API is started with, reset before each test. */
    private TestLuminel luminel;

    @BeforeEach
    void installedInTheClientsLevel() {
        luminel = TestLuminel.start().status(TestLuminel.Status.ownRenderer());
        LuminelCheck.clientStarted(true);
        Minecraft.getInstance().level = new Level();
        Minecraft.getInstance().player = null;
        luminel.enterLevel(Minecraft.getInstance().level);
    }

    @Test
    void everyJavaExampleInTheGuideIsHeldHereVerbatim() throws IOException {
        List<String> examples = HeldExamples.in("luminel.guide");
        assertFalse(examples.isEmpty(), "the guide has Java examples");
        assertEquals(List.of(), HeldExamples.notHeld(examples), "not held verbatim in dev.luminel.examples");
    }

    @Test
    void aGlowingFaceIsMarkedAndDrawsItsOwnCopyOnlyWhereLuminelLightsItAndTheMarkDoesNotHold() {
        GlowingFace.register();
        assertTrue(luminel.marksFullBright(mymod));
        assertEquals(LuminelApi.FULL_BRIGHT_ALPHA, GlowingFace.vertexAlpha());
        assertFalse(GlowingFace.drawsOwnCopy(), "Luminel's own renderer keeps the mark");
        luminel.status(TestLuminel.Status.ownRenderer().keepsFullBright(false));
        assertTrue(GlowingFace.drawsOwnCopy());
        luminel.status(TestLuminel.Status.none());
        assertFalse(GlowingFace.drawsOwnCopy(), "nothing lights the face");
        LuminelCheck.clientStarted(false);
        assertEquals(255, GlowingFace.vertexAlpha());
        assertFalse(GlowingFace.drawsOwnCopy());
        mymod.marksFullBright(false);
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
        assertEquals(List.of(PointLight.at(4.5, 64.5, -1.5).color(0xFFAA33).reach(14).standsIn(true)),
            luminel.lights(mymod), "the lamp's color, reaching as far as its block's light level, standing in");
        assertEquals(1F, lamp.haloStrength(), "the halo whole until a frame draws the light");
        luminel.frame();
        assertEquals(0F, lamp.haloStrength(), "Luminel draws the light whole, so the halo is gone");
        luminel.visibility(0.25F);
        assertEquals(0.75F, lamp.haloStrength(), "the halo fades out as the light fades in");
        lamp.setRemoved();
        assertEquals(List.of(), luminel.lights(mymod));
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
    void aBlockEntityTheModDoesNotOwnHasAGroupRenewedEachTickAndGoneAtOnceAsItIsRemoved() {
        BlockEntity lamp = new BlockEntity();
        lamp.place(Minecraft.getInstance().level, new BlockPos(4, 64, -2));
        BlockEntity other = new BlockEntity();
        other.place(Minecraft.getInstance().level, new BlockPos(8, 64, -2));
        assertEquals(0F, ForeignLamps.visibility(lamp),
            "nothing drawn before its first tick, and no group made by asking");
        for (int tick = 0; tick < 15; tick++) {
            ForeignLamps.tick(lamp, 0x33AAFF);
            ForeignLamps.tick(other, 0xFF3311);
            luminel.tick();
        }
        PointLight otherLight = PointLight.at(8.5, 64.5, -1.5).color(0xFF3311).reach(8);
        assertEquals(List.of(PointLight.at(4.5, 64.5, -1.5).color(0x33AAFF).reach(8), otherLight),
            luminel.lights(mymod), "a group each, its lease renewed every tick");
        assertEquals(2, luminel.groups(mymod).size());
        luminel.frame();
        assertEquals(1F, ForeignLamps.visibility(lamp), "drawn whole, so its halo is gone");
        ForeignLamps.removed(lamp);
        assertEquals(List.of(otherLight), luminel.lights(mymod), "the removed one's light gone at once");
        assertEquals(0F, ForeignLamps.visibility(lamp), "its halo's renderer hears it is gone");
        assertEquals(1F, ForeignLamps.visibility(other));
        luminel.tick(10);
        assertEquals(List.of(), luminel.lights(mymod), "the other's gone once a lease passes without its tick");
    }

    @Test
    void theStripSetsOneLightARunEachTickAndAsksByPlace() {
        LuminelStrip strip = new LuminelStrip(Minecraft.getInstance().level);
        List<LuminelStrip.Run> runs = List.of(new LuminelStrip.Run(0, 65, 0, 4, 65, 0, 0xFF2010, 0x1020FF, 1F),
            new LuminelStrip.Run(4, 65, 0, 4, 65, 6, 0xFF2010, 0xFF2010, 0.5F));
        strip.tick(runs, 0, -1, 0);
        assertEquals(SegmentLight.between(0, 65, 0, 4, 65, 0).colors(0xFF2010, 0x1020FF).reach(6).facing(0, -1, 0),
            luminel.lights(mymod).get(0), "the first run red at its first end, blue at its second");
        strip.tick(runs.subList(0, 1), 0, -1, 0);
        assertEquals(List.of("lease 20", "set 2 lights", "set 1 lights"), luminel.calls());
        luminel.frame();
        assertTrue(strip.drawn(0));
        assertFalse(strip.drawn(1), "the second run is gone");
        strip.removed();
    }

    @Test
    void theStripGoesWithItsLevelAndLightsNoOther() {
        LuminelStrip strip = new LuminelStrip(Minecraft.getInstance().level);
        List<LuminelStrip.Run> runs = List.of(new LuminelStrip.Run(0, 65, 0, 4, 65, 0, 0xFF2010, 0x1020FF, 1F));
        strip.tick(runs, 0, -1, 0);
        luminel.leaveLevel();
        Minecraft.getInstance().level = new Level();
        luminel.enterLevel(Minecraft.getInstance().level);
        strip.tick(runs, 0, -1, 0);
        assertEquals(List.of(), luminel.lights(mymod), "a last tick from the old level lights nothing in the next");
    }

    @Test
    void aRunKeepsEachPiecesLightByItsBlockAndPassesItOnAsRunsSplit() {
        LuminelRun east = new LuminelRun();
        LuminelRun west = new LuminelRun();
        BlockPos first = new BlockPos(0, 64, 0);
        BlockPos second = new BlockPos(1, 64, 0);
        LuminelRun.Piece red = new LuminelRun.Piece(first, 0xFF2010);
        LuminelRun.Piece blue = new LuminelRun.Piece(second, 0x1020FF);
        east.tick(List.of(red, blue));
        east.tick(List.of(blue, red));
        SegmentLight blueStrip = SegmentLight.between(1, 64.05, 0.5, 2, 64.05, 0.5).color(0x1020FF).facing(0, 1, 0)
            .standsInFor(10);
        assertEquals(Map.of(first.asLong(), SegmentLight.between(0, 64.05, 0.5, 1, 64.05, 0.5).color(0xFF2010)
            .facing(0, 1, 0).standsInFor(10), second.asLong(), blueStrip),
            luminel.keyedLights(keyedGroup(0)), "a strip each, kept by its block in either order");
        luminel.visibility(keyedGroup(0), second.asLong(), 0.4F);
        east.tick(List.of(red));
        west.tick(List.of(blue));
        assertEquals(List.of("lease 20, shareKeys true", "set 2 lights by key", "set 2 lights by key",
            "set 1 lights by key", "lease 20, shareKeys true", "set 1 lights by key"), luminel.calls());
        luminel.frame();
        assertEquals(0.4F, west.visibility(second), "the blue piece's light passed on, at its fade");
        assertEquals(0F, east.visibility(second));
        assertEquals(1F, east.visibility(first));
    }

    @Test
    void theSignBreathesInOneGroupAndStepsOnlyItsFailingTube() {
        BlockEntity block = new BlockEntity();
        block.place(Minecraft.getInstance().level, new BlockPos(8, 70, -3));
        Map<NeonSign.Piece, SegmentLight> pieces = tubesOf(block);
        NeonSign sign = new NeonSign();
        long[] times = {18, 58, 78};
        float[] breaths = {1F, 0.5F, 0.75F}; // two ticks on, where the eased tubes get by the next tick
        for (int at = 0; at < times.length; at++) {
            Minecraft.getInstance().level.setGameTime(times[at]);
            sign.tick(block, pieces, 1);
            Map<Object, Light> lit = luminel.keyedLights(keyedGroup(0));
            for (int piece = 0; piece < 2; piece++) {
                Light breathing = lit.get(new NeonSign.Piece(0, piece));
                assertTrue(breathing.smooth(), "tube 0 eased at " + times[at]);
                assertEquals(breaths[at], breathing.intensity(), CLOSE_FLOAT, "tube 0's breath at " + times[at]);
                assertFalse(lit.get(new NeonSign.Piece(1, piece)).smooth(), "tube 1 stepped at " + times[at]);
            }
            sign.tick(block, pieces, 1);
            assertEquals(lit, luminel.keyedLights(keyedGroup(0)), "the same tick again, the same");
        }
        assertEquals(1, luminel.groups(mymod).size(), "one group for the whole sign");
    }

    @Test
    void theFailingTubeBuzzesUnderATenthAndDropsOutAtMostThreeTimesASecondUnlikeAnotherSign() {
        BlockEntity first = new BlockEntity();
        first.place(Minecraft.getInstance().level, new BlockPos(8, 70, -3));
        BlockEntity second = new BlockEntity();
        second.place(Minecraft.getInstance().level, new BlockPos(-40, 64, 12));
        Map<NeonSign.Piece, SegmentLight> firstPieces = tubesOf(first);
        Map<NeonSign.Piece, SegmentLight> secondPieces = tubesOf(second);
        NeonSign firstSign = new NeonSign();
        NeonSign secondSign = new NeonSign();
        List<Long> firstDropOuts = new ArrayList<>();
        List<Long> secondDropOuts = new ArrayList<>();
        for (long time = 0; time < SIGN_TICKS; time++) {
            Minecraft.getInstance().level.setGameTime(time);
            firstSign.tick(first, firstPieces, 1);
            secondSign.tick(second, secondPieces, 1);
            noteFailingTube(keyedGroup(0), time, firstDropOuts);
            noteFailingTube(keyedGroup(1), time, secondDropOuts);
        }
        assertAtMostThreeASecond(firstDropOuts);
        assertAtMostThreeASecond(secondDropOuts);
        assertFalse(firstDropOuts.isEmpty(), "the first sign's tube drops out");
        assertFalse(secondDropOuts.isEmpty(), "and the second's");
        assertNotEquals(firstDropOuts, secondDropOuts, "the two signs not in step");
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
        assertEquals(List.of(PointLight.at(3.5, 0.5, 0.5).color(0xFFAA33).reach(14)), luminel.lights(mymod));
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
        LitFrame frame = TestLuminel.newFrame(new Matrix4f(), 4, 64, -2, 0.5F);
        luminel.callAfterLights(frame);
        assertEquals(4, frame.beforeTranslucents().size(), "a strip each side of the lamp");
        assertEquals(Corner.blended(0x30FFAA33), TestLuminel.cornersBeforeTranslucents(frame).get(0).argb(),
            "blended, recoloring the game light the halo shows over");
        luminel.status(TestLuminel.Status.ownRenderer().afterLights(false));
        assertTrue(LuminelHalos.drawnInOwnPass(), "Luminel does not call, so the mod's own hook draws");
        LitFrame uncalled = TestLuminel.newFrame(new Matrix4f(), 4, 64, -2, 0.5F);
        luminel.callAfterLights(uncalled);
        assertEquals(0, uncalled.beforeTranslucents().size());
    }

    @Test
    void halosThatThrowAreDrawnInTheModsOwnPassFromThenOn() {
        LuminelHalos.register(quads -> {
            throw new IllegalStateException("a mod's mistake");
        });
        assertFalse(LuminelHalos.drawnInOwnPass());
        assertThrows(IllegalStateException.class,
            () -> luminel.callAfterLights(TestLuminel.newFrame(new Matrix4f(), 4, 64, -2, 0.5F)));
        assertTrue(LuminelHalos.drawnInOwnPass(), "Luminel no longer calls, so the mod's own hook draws");
    }

    @Test
    void aHaloIsFullByItsLampAndGoneAtItsEdge() {
        LitFrame frame = TestLuminel.newFrame(4, 64, -2);
        LuminelHalos.floor(frame.beforeTranslucents(), 4.5, 64.5, -1.5, 0xFFAA33, 0.5F);
        List<Corner> corners = TestLuminel.cornersBeforeTranslucents(frame);
        assertEquals(new Corner(4, 64.5, -2, Corner.blended(0x30FFAA33)), corners.get(0),
            "the first corner half a block north-west of the lamp, alpha 96 at half strength");
        assertEquals(new Corner(3, 64.5, -3, 0), corners.get(3), "the fourth at the halo's edge, clear");
    }

    @Test
    void aSignsGlowSamplesItsWholeTextureTintedByItsColor() {
        LitFrame frame = TestLuminel.newFrame(4, 64, -2);
        SignGlow.draw(frame.additiveBeforeTranslucents(), 4, 64, -3, 0xFFFF8000);
        List<Corner> corners = TestLuminel.cornersBeforeTranslucents(frame);
        Optional<String> glow = Optional.of("mymod:textures/misc/sign_glow.png");
        assertEquals(new Corner(5, 65, -3, 0F, 0F, Corner.added(0xFFFF8000), glow), corners.get(0),
            "the texture's top left at the face's, seen from the north, where east lies left");
        assertEquals(new Corner(4, 64, -3, 1F, 1F, Corner.added(0xFFFF8000), glow), corners.get(2));
    }

    @Test
    void aHaloAtNoStrengthTakesNoRoom() {
        LitFrame frame = TestLuminel.newFrame(4, 64, -2);
        LuminelHalos.floor(frame.beforeTranslucents(), 4.5, 64.5, -1.5, 0xFFAA33, 0F);
        LuminelHalos.floor(frame.beforeTranslucents(), 4.5, 64.5, -1.5, 0xFFAA33, 0.004F);
        assertEquals(0, frame.beforeTranslucents().size(), "a clear halo would still take four quads of MAX_QUADS");
    }

    @Test
    void aHaloIsDrawnWholeOrNotAtAll() {
        LitFrame frame = TestLuminel.newFrame(4, 64, -2);
        fill(frame.beforeTranslucents(), LitQuads.MAX_QUADS - 3);
        LuminelHalos.floor(frame.beforeTranslucents(), 4.5, 64.5, -1.5, 0xFFAA33, 0.5F);
        assertEquals(LitQuads.MAX_QUADS - 3, frame.beforeTranslucents().size(), "no room for its four strips");
    }

    @Test
    void aPlacementPreviewDrawsTheFacesTheCameraSeesWholeOrNotAtAll() {
        LitFrame frame = TestLuminel.newFrame(0, 70, 0);
        PlacementPreview.draw(frame, new BlockPos(4, 64, -2), 0x6033AAFF);
        List<Corner> corners = TestLuminel.cornersAfterTranslucents(frame);
        assertEquals(3 * 4, corners.size(), "three faces, as overlay quads");
        assertEquals(3.998, corners.get(0).x(), CLOSE_FLOAT, "the west face first, as the camera lies west");
        assertEquals(65.002, corners.get(4).y(), CLOSE_FLOAT, "then the top, as the camera lies above");
        assertEquals(-0.998, corners.get(8).z(), CLOSE_FLOAT, "then the south face, the camera south");
        LitFrame full = TestLuminel.newFrame(0, 70, 0);
        fill(full.beforeTranslucents(), LitQuads.MAX_QUADS - 2);
        PlacementPreview.draw(full, new BlockPos(4, 64, -2), 0x6033AAFF);
        assertEquals(List.of(), TestLuminel.cornersAfterTranslucents(full), "no room for all three faces, so none");
    }

    /** A sign's two tubes on the north face of its block, two pieces each, by tube and piece. */
    private static Map<NeonSign.Piece, SegmentLight> tubesOf(BlockEntity sign) {
        BlockPos pos = sign.getBlockPos();
        Map<NeonSign.Piece, SegmentLight> pieces = new HashMap<>();
        for (int tube = 0; tube < 2; tube++) {
            for (int piece = 0; piece < 2; piece++) {
                double x = pos.getX() + 0.5 * piece;
                double y = pos.getY() + 0.25 + 0.5 * tube;
                pieces.put(new NeonSign.Piece(tube, piece),
                    SegmentLight.between(x, y, pos.getZ(), x + 0.5, y, pos.getZ()).color(0xFF2080).facing(0, 0, -1));
            }
        }
        return pieces;
    }

    /** The mod's group lit at that place among its groups, which the example keeps by key. */
    @SuppressWarnings("unchecked")
    private <K> KeyedLightGroup<K> keyedGroup(int at) {
        return (KeyedLightGroup<K>) luminel.groups(mymod).get(at);
    }

    /**
     * Checks the sign's failing tube at that game time, both pieces at one intensity, out or under a tenth below the
     * breath of the time the next frames show, and notes the time if it is out.
     */
    private void noteFailingTube(KeyedLightGroup<Object> sign, long time, List<Long> dropOuts) {
        Map<Object, Light> lit = luminel.keyedLights(sign);
        float buzz = lit.get(new NeonSign.Piece(1, 0)).intensity();
        float breath = NeonSign.breath(time + 1);
        assertEquals(buzz, lit.get(new NeonSign.Piece(1, 1)).intensity(), "one buzz for the tube at " + time);
        if (buzz == DROPPED_OUT) {
            dropOuts.add(time);
        } else {
            assertTrue(buzz >= 0.9F * breath && buzz <= breath, buzz + " under a breath of " + breath + " at " + time);
        }
    }

    /** Checks that no 20 ticks see the tube drop out more than three times, a drop-out lasting while it stays out. */
    private static void assertAtMostThreeASecond(List<Long> dropOuts) {
        Set<Long> out = new HashSet<>(dropOuts);
        List<Long> onsets = dropOuts.stream().filter(time -> !out.contains(time - 1)).toList();
        for (long onset : onsets) {
            long inASecond = onsets.stream().filter(time -> time >= onset && time < onset + 20).count();
            assertTrue(inASecond <= 3, inASecond + " drop-outs in the second from " + onset);
        }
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
