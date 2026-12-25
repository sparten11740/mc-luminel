package dev.luminel.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.api.Light;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import dev.luminel.backend.BackendSelector;
import dev.luminel.lights.Inspection;
import dev.luminel.lights.LightReason;
import dev.luminel.render.LightDetail;
import dev.luminel.render.PassTiming;
import dev.luminel.render.ShadingCounts;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
//? if <26.4 || !neoforge
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The client command {@code /luminel}, for trying the library out and debugging mods' lights: it places test lights
 * through the public API as any mod would, holds the backend, shader-pack, shadow, translucents and light-detail
 * settings until the game restarts, keeps the debug line's in the player's settings, opens the settings screen, and
 * reports what is drawn and why. The same on every loader, each handing it its own command source type ({@code S}).
 */
public final class LuminelCommand<S> {
    /** How far off the face looked at a light is placed, in blocks, so it is not inside the surface it lights. */
    private static final double OFF_FACE = 0.5;
    /** How far off the face looked at a segment light lies, in blocks: close, as a strip on that face would. */
    private static final double SEGMENT_OFF_FACE = 0.1;
    /** A test segment's length in blocks unless asked for otherwise, and the longest it may be. */
    private static final float DEFAULT_LENGTH = 6F;
    private static final float LONGEST_SEGMENT = 64F;
    /** How far ahead a light is placed when the player looks at nothing, in blocks. */
    private static final double AHEAD = 4.0;
    /** A test light's reach in blocks and intensity unless asked for otherwise. */
    private static final float DEFAULT_REACH = 8F;
    private static final float DEFAULT_INTENSITY = 1F;
    /** The words of {@code shaderpacks}. */
    private static final String DRAW = "draw";
    private static final String SKIP = "skip";
    /** The words of the commands that switch something on or off, and of {@code halfres}. */
    private static final String ON = "on";
    private static final String OFF = "off";
    /** The word of {@code lights} listing the last frame's ranking around the backend's cap. */
    private static final String CAP = "cap";
    /** What the status says of something the lights could light but the backend or setup drawing now does not. */
    private static final String NOT_LIT_HERE = "not lit here";

    private final LuminelClient client;
    private final Feedback<S> feedback;
    private final TestLights testLights;
    /** The frames by light shader since the last status, counted apart so that it cuts no other reader's count. */
    private final ShadingCounts.Window shadings;

    private LuminelCommand(LuminelClient client, Feedback<S> feedback) {
        this.client = client;
        this.feedback = feedback;
        testLights = client.testLights();
        shadings = client.depthLights().shadingWindow();
    }

    /** How a loader's command source is answered: a line of success, or of failure. */
    public interface Feedback<S> {
        void success(S source, Component message);

        void failure(S source, Component message);
    }

    /** Adds the command to a loader's client command dispatcher, answering through {@code feedback}. */
    public static <S> void register(CommandDispatcher<S> dispatcher, LuminelClient client, Feedback<S> feedback) {
        dispatcher.register(new LuminelCommand<>(client, feedback).tree());
    }

    /** NeoForge validates the client's suggestions when it merges the command trees at login. */
    private static <S> SuggestionProvider<S> suggestions(Supplier<Stream<String>> names) {
        //? if >=26.4 && neoforge {
        /*return new LocalSuggestions(names).toBrigadier();
        *///?} else
        return (context, builder) -> SharedSuggestionProvider.suggest(names.get(), builder);
    }

    /** The command's words and arguments, each running its part. */
    private LiteralArgumentBuilder<S> tree() {
        SuggestionProvider<S> colors = suggestions(() -> Colors.names().stream());
        SuggestionProvider<S> backends = suggestions(() ->
            Stream.concat(Stream.of(ClientConfig.AUTO), client.selector().ids().stream()));
        SuggestionProvider<S> owners = suggestions(() -> Stream.concat(
            Stream.of(CAP), Inspection.owners(client.registry()).stream().map(Inspection.OwnerRow::owner)));
        return literal(Luminel.MOD_ID)
            .then(literal("light")
                .then(argument("color", StringArgumentType.word()).suggests(colors)
                    .executes(context -> light(context, DEFAULT_REACH, DEFAULT_INTENSITY, 1F))
                    .then(argument("reach", FloatArgumentType.floatArg(0.1F, Light.MAX_REACH))
                        .executes(context -> light(context, FloatArgumentType.getFloat(context, "reach"),
                            DEFAULT_INTENSITY, 1F))
                        .then(argument("intensity", FloatArgumentType.floatArg(0F, 1F))
                            .executes(context -> light(context, FloatArgumentType.getFloat(context, "reach"),
                                FloatArgumentType.getFloat(context, "intensity"), 1F))
                            .then(argument("count", FloatArgumentType.floatArg(1F, Light.MAX_COUNT))
                                .executes(context -> light(context, FloatArgumentType.getFloat(context, "reach"),
                                    FloatArgumentType.getFloat(context, "intensity"),
                                    FloatArgumentType.getFloat(context, "count"))))))))
            .then(literal("segment")
                .then(argument("color", StringArgumentType.word()).suggests(colors)
                    .executes(context -> segment(context, DEFAULT_LENGTH, DEFAULT_REACH))
                    .then(argument("length", FloatArgumentType.floatArg(0.5F, LONGEST_SEGMENT))
                        .executes(context -> segment(context, FloatArgumentType.getFloat(context, "length"),
                            DEFAULT_REACH))
                        .then(argument("reach", FloatArgumentType.floatArg(0.1F, Light.MAX_REACH))
                            .executes(context -> segment(context, FloatArgumentType.getFloat(context, "length"),
                                FloatArgumentType.getFloat(context, "reach")))))))
            .then(literal("grid")
                .then(argument("count", IntegerArgumentType.integer(1, LightGrid.MOST_LIGHTS))
                    .executes(context -> grid(context, LightGrid.DEFAULT_SPACING, DEFAULT_REACH))
                    .then(argument("spacing", FloatArgumentType.floatArg(0.5F))
                        .executes(context -> grid(context, FloatArgumentType.getFloat(context, "spacing"),
                            DEFAULT_REACH))
                        .then(argument("reach", FloatArgumentType.floatArg(0.1F, Light.MAX_REACH))
                            .executes(context -> grid(context, FloatArgumentType.getFloat(context, "spacing"),
                                FloatArgumentType.getFloat(context, "reach")))))))
            .then(literal("clear").executes(this::clear))
            .then(literal("backend")
                .then(argument("id", StringArgumentType.word()).suggests(backends)
                    .executes(this::backend)))
            .then(literal("shaderpacks")
                .then(literal(DRAW).executes(context -> underShaderPacks(context, true)))
                .then(literal(SKIP).executes(context -> underShaderPacks(context, false))))
            .then(literal("shadows")
                .then(literal(ON).executes(context -> shadows(context, true)))
                .then(literal(OFF).executes(context -> shadows(context, false))))
            .then(literal("translucents")
                .then(literal(ON).executes(context -> translucents(context, true)))
                .then(literal(OFF).executes(context -> translucents(context, false))))
            .then(literal("beams")
                .then(literal(ON).executes(context -> beams(context, true)))
                .then(literal(OFF).executes(context -> beams(context, false))))
            .then(literal("fullbright")
                .then(literal(ON).executes(context -> fullBright(context, true)))
                .then(literal(OFF).executes(context -> fullBright(context, false))))
            .then(literal("halfres")
                .then(literal(ClientConfig.AUTO).executes(context -> halfResolution(context, LightDetail.AUTO)))
                .then(literal(ON).executes(context -> halfResolution(context, LightDetail.HALF)))
                .then(literal(OFF).executes(context -> halfResolution(context, LightDetail.FULL))))
            .then(lightDetails())
            .then(literal("settings").executes(context -> settings()))
            .then(literal("status").executes(this::status))
            .then(literal("lights").executes(context -> lights(context, null))
                .then(argument("owner", StringArgumentType.word()).suggests(owners)
                    .executes(this::lightsOf)
                    .then(literal(CAP)
                        .executes(context -> atCap(context, StringArgumentType.getString(context, "owner"))))))
            .then(literal("owners").executes(this::owners))
            .then(literal("debug")
                .then(literal(ON).executes(context -> debug(context, true)))
                .then(literal(OFF).executes(context -> debug(context, false))))
            .then(literal("debugline")
                .then(literal(ON).executes(context -> debugLine(context, true)))
                .then(literal(OFF).executes(context -> debugLine(context, false))));
    }

    /** The word {@code detail} with each light detail's own after it. */
    private LiteralArgumentBuilder<S> lightDetails() {
        LiteralArgumentBuilder<S> words = literal("detail");
        for (LightDetail detail : LightDetail.values()) {
            words.then(literal(detail.word()).executes(context -> lightDetail(context, detail)));
        }
        return words;
    }

    /** A literal word of the command, for this loader's source type. */
    private LiteralArgumentBuilder<S> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    /** An argument of the command, for this loader's source type. */
    private <T> RequiredArgumentBuilder<S, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    /** Places a point light where the player looks, counting as {@code count} lights. */
    private int light(CommandContext<S> context, float reach, float intensity, float count) {
        String word = StringArgumentType.getString(context, "color");
        int rgb = color(context, word);
        if (rgb < 0) {
            return 0;
        }
        Vec3 at = lookedAt(OFF_FACE);
        testLights.add(List.of(PointLight.at(at.x, at.y, at.z).color(rgb).reach(reach).intensity(intensity)
            .countsAs(count)));
        feedback.success(context.getSource(), Component.literal(String.format(Locale.ROOT,
            "Light %s, reach %.1f%s, at %.1f %.1f %.1f", word, reach, DebugReport.counted(count), at.x, at.y, at.z)));
        return 1;
    }

    /** Places a segment light centered where the player looks, lying on the face looked at and facing out of it. */
    private int segment(CommandContext<S> context, float length, float reach) {
        String word = StringArgumentType.getString(context, "color");
        int rgb = color(context, word);
        if (rgb < 0) {
            return 0;
        }
        Vec3 center = lookedAt(SEGMENT_OFF_FACE);
        Direction face = faceLookedAt();
        Vec3 half = alongFace(face).scale(length / 2.0);
        SegmentLight segment = SegmentLight.between(center.x - half.x, center.y - half.y, center.z - half.z,
            center.x + half.x, center.y + half.y, center.z + half.z).color(rgb).reach(reach);
        testLights.add(List.of(face == null ? segment
            : segment.facing(face.getStepX(), face.getStepY(), face.getStepZ())));
        feedback.success(context.getSource(), Component.literal(String.format(Locale.ROOT,
            "Segment %s, %.1f long, reach %.1f%s", word, length, reach,
            face == null ? "" : ", facing " + face.name().toLowerCase(Locale.ROOT))));
        return 1;
    }

    /** The color of that word, or -1, the player told so, when it names none. */
    private int color(CommandContext<S> context, String word) {
        int rgb = Colors.parse(word);
        if (rgb < 0) {
            feedback.failure(context.getSource(), Component.literal("No color called " + word + ": a name ("
                + String.join(", ", Colors.names()) + ") or rrggbb"));
        }
        return rgb;
    }

    /** Where the player looks: {@code offFace} blocks off the face under the crosshair, or ahead when there is none. */
    private static Vec3 lookedAt(double offFace) {
        Minecraft minecraft = Minecraft.getInstance();
        HitResult hit = minecraft.hitResult;
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            Direction face = blockHit.getDirection();
            return blockHit.getLocation().add(face.getStepX() * offFace, face.getStepY() * offFace,
                face.getStepZ() * offFace);
        }
        LocalPlayer player = minecraft.player;
        Vec3 look = player.getLookAngle();
        return player.getEyePosition().add(look.x * AHEAD, look.y * AHEAD, look.z * AHEAD);
    }

    /** The face of the block under the crosshair, or null when the player looks at no block. */
    private static Direction faceLookedAt() {
        HitResult hit = Minecraft.getInstance().hitResult;
        return hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK
            ? blockHit.getDirection() : null;
    }

    /** The unit way a test segment runs: level along a wall, or across the view on a floor, a ceiling or nothing. */
    private static Vec3 alongFace(Direction face) {
        if (face == null || face.getAxis() == Direction.Axis.Y) {
            double yaw = Math.toRadians(Minecraft.getInstance().player.getYRot());
            return new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        }
        return new Vec3(-face.getStepZ(), 0, face.getStepX());
    }

    /** Places a square grid of {@code count} lights round the player at their eye height, for timing the pass. */
    private int grid(CommandContext<S> context, float spacing, float reach) {
        int count = IntegerArgumentType.getInteger(context, "count");
        Vec3 eye = Minecraft.getInstance().player.getEyePosition();
        testLights.add(LightGrid.round(eye, count, spacing, reach));
        feedback.success(context.getSource(), Component.literal(count + " lights in a grid, " + spacing
            + " blocks apart"));
        return count;
    }

    private int clear(CommandContext<S> context) {
        int cleared = testLights.clear();
        feedback.success(context.getSource(), Component.literal("Cleared " + cleared + " test lights"));
        return cleared;
    }

    /** Holds the pick to the backend with that id, to compare them on one scene, or lets it go with {@code auto}. */
    private int backend(CommandContext<S> context) {
        String id = StringArgumentType.getString(context, "id");
        BackendSelector selector = client.selector();
        if (id.equals(ClientConfig.AUTO)) {
            selector.hold(null);
            feedback.success(context.getSource(), Component.literal("Backend picked by preference: "
                + selector.pick().id()));
            return 1;
        }
        if (!selector.ids().contains(id)) {
            feedback.failure(context.getSource(), Component.literal("No backend called " + id + ": "
                + ClientConfig.AUTO + ", " + String.join(", ", selector.ids())));
            return 0;
        }
        selector.hold(id);
        boolean draws = selector.pick().id().equals(id);
        feedback.success(context.getSource(), Component.literal("Backend held to " + id
            + (draws ? "" : ", which cannot draw now, so nothing is drawn until it can")));
        return 1;
    }

    /** Draws the lights over a shader pack's picture or leaves them out under one, until the game restarts. */
    private int underShaderPacks(CommandContext<S> context, boolean draw) {
        client.selector().drawUnderShaderPacks(draw);
        feedback.success(context.getSource(), Component.literal(draw
            ? "Lights drawn under shader packs, over the pack's picture"
            : "No light drawn under shader packs; mods keep their own fallbacks there"));
        return 1;
    }

    /** Lets solid blocks stop the lights that ask, or not, until the game restarts. */
    private int shadows(CommandContext<S> context, boolean on) {
        client.shadows(on);
        boolean drawn = client.activeBackend().capabilities().shadows();
        feedback.success(context.getSource(), Component.literal(on
            ? "Shadows on" + (drawn ? "" : ", though the backend drawing cannot draw them")
            : "Shadows off: light passes walls to its reach"));
        return 1;
    }

    /** Has our renderer work the lights out at every pixel or only some of them, until the game restarts. */
    private int lightDetail(CommandContext<S> context, LightDetail detail) {
        client.depthLights().lightDetail(detail);
        feedback.success(context.getSource(), Component.literal("Light detail " + detail.word()
            + " from the next frame; /luminel status says which pixels are shaded"));
        return 1;
    }

    /** {@link #lightDetail} by the words of the setting it replaced: auto, on for every 2nd pixel or off for all. */
    private int halfResolution(CommandContext<S> context, LightDetail detail) {
        client.depthLights().lightDetail(detail);
        feedback.success(context.getSource(), Component.literal("Half resolution " + detail.halfWord()
            + " from the next frame; /luminel status says whether it is in use"));
        return 1;
    }

    /** Lights water, glass and ice by a second pass, or leaves them unlit, until the game restarts. */
    private int translucents(CommandContext<S> context, boolean on) {
        client.depthLights().translucents(on);
        feedback.success(context.getSource(), Component.literal(on
            ? "Translucents on" + (client.translucentsLit() ? "" : ", though not lit where the lights are drawn now")
            : "Translucents off: water and glass show only the light behind them"));
        return 1;
    }

    /** Shows spot lights' beams in the air where a mod asks for it, or none, until the game restarts. */
    private int beams(CommandContext<S> context, boolean on) {
        client.depthLights().beams(on);
        feedback.success(context.getSource(), Component.literal(on
            ? "Beams on" + (client.beamsDrawn() ? ": a spot light a mod gives haze shows its beam in the air"
                : ", though not drawn where the lights are drawn now")
            : "Beams off: spot lights light surfaces alone"));
        return 1;
    }

    /** Leaves art mods mark full-bright as drawn, or lights it as any surface, until the game restarts. */
    private int fullBright(CommandContext<S> context, boolean on) {
        client.depthLights().fullBright(on);
        feedback.success(context.getSource(), Component.literal(on
            ? "Full-bright marks on" + (client.fullBrightKept() ? ": art a mod marks full-bright is left as drawn"
                : ", though not kept where the lights are drawn now")
            : "Full-bright marks off: art a mod marks full-bright is lit as any surface"));
        return 1;
    }

    /** Shows Luminel's line on the debug screen or hides it, kept in config/luminel.json for the next start too. */
    private int debugLine(CommandContext<S> context, boolean show) {
        boolean kept = Settings.DEBUG_LINE.choose(client, show) == ClientConfig.Saved.KEPT;
        String now = show ? "Debug screen line shown" : "Debug screen line hidden";
        feedback.success(context.getSource(), Component.literal(kept ? now + ", kept in config/luminel.json"
            : now + " until the game restarts: Luminel could not keep it in config/luminel.json"));
        return 1;
    }

    /** Opens the settings screen, whose choices are kept in config/luminel.json. */
    private int settings() {
        client.askSettings();
        return 1;
    }

    private int status(CommandContext<S> context) {
        LightStatus status = LuminelApi.status();
        String kinds = status.kinds().stream().map(Class::getSimpleName).sorted().collect(Collectors.joining(", "));
        int backendCap = client.activeBackend().maxLights();
        int maxLights = status.maxLights().orElse(0);
        String message = String.format(Locale.ROOT, "Backend %s%s, %s, at most %d lights%s (%s); %d placed"
            + " (%d by this command), chosen in %s; Iris %s, lights under shader packs %s, shadows %s, translucents %s,"
            + " beams %s, particles %s, hand %s, standing in %s, half resolution %s; full-bright marks %s;"
            + " light detail %s",
            status.backend(),
            client.selector().held() == null ? "" : " (held)", status.drawing() ? "drawing" : "not drawing",
            maxLights, maxLights < backendCap ? " by maxLights, of " + backendCap : "", kinds,
            client.registry().count(), testLights.count(), client.registry().choiceCost(),
            client.iris().present() ? (status.shaderPack() ? "pack in use" : "no pack") : "absent",
            client.selector().drawsUnderShaderPacks() ? "drawn" : "skipped", shadowsName(status), translucentsName(),
            beamsName(), particlesName(), handName(),
            status.standIns() ? client.depthLights().standInsSummary() : "not drawn by this backend",
            halfResolutionName(), fullBrightName(status), lightDetailName());
        feedback.success(context.getSource(), Component.literal(message));
        PassTiming.GAME.read(System.nanoTime());
        String report = client.activeBackend().report();
        if (report != null) {
            feedback.success(context.getSource(), Component.literal(report));
        }
        feedback.success(context.getSource(), Component.literal("Game light changes taken: "
            + client.depthLights().terrainSummary()));
        feedback.success(context.getSource(), Component.literal("GPU: " + client.depthLights().gpuSummary()));
        if (client.activeBackend() == client.depthLights()) {
            feedback.success(context.getSource(), Component.literal("Frames by light shader since the last status: "
                + shadings.take()));
        }
        feedback.success(context.getSource(), Component.literal("Block lights: " + client.blockLights().report()));
        feedback.success(context.getSource(), Component.literal("Item and entity lights: "
            + client.entityLights().report()));
        return 1;
    }

    /** Lists the lights nearest the camera, of one mod or of every mod for null, and why each is drawn or not. */
    private int lights(CommandContext<S> context, String owner) {
        DebugReport.lights(client, owner).forEach(line -> feedback.success(context.getSource(), line));
        return 1;
    }

    /** Lists one mod's lights nearest the camera, or for {@code cap} every mod's lights ranked around the cap. */
    private int lightsOf(CommandContext<S> context) {
        String owner = StringArgumentType.getString(context, "owner");
        return owner.equals(CAP) ? atCap(context, null) : lights(context, owner);
    }

    /** Lists the last frame's ranking around the backend's cap, of one mod or of every mod for null. */
    private int atCap(CommandContext<S> context, String owner) {
        DebugReport.atCap(client, owner).forEach(line -> feedback.success(context.getSource(), line));
        return 1;
    }

    /** Lists each mod's lights and what became of them. */
    private int owners(CommandContext<S> context) {
        DebugReport.owners(client).forEach(line -> feedback.success(context.getSource(), line));
        return 1;
    }

    /** Draws the lights near the camera as lines in the world, or stops, until the game restarts. */
    private int debug(CommandContext<S> context, boolean on) {
        client.debug().on(on);
        feedback.success(context.getSource(), Component.literal(on
            ? "Debug overlay on: " + LightReason.Look.legend()
            : "Debug overlay off"));
        return 1;
    }

    /** Whether shadows are drawn, as the status says, or why not: off by the player, or beyond the backend. */
    private String shadowsName(LightStatus status) {
        if (status.shadows()) {
            return ON;
        }
        return client.shadows() ? "not drawn by this backend" : OFF;
    }

    /** Whether particles are lit, with the batches Luminel's particle shader drew last frame, or not here. */
    private String particlesName() {
        if (!client.particlesLit()) {
            return NOT_LIT_HERE;
        }
        int batches = client.depthLights().particleBatches();
        return batches == 0 ? "on, none drawn by Luminel's shader"
            : String.format(Locale.ROOT, "lit (%d batch%s)", batches, batches == 1 ? "" : "es");
    }

    /**
     * Whether the hand is lit: by Luminel's lightmap last frame, by none as no light reached the eye, or with its
     * lightmap drawn and not taken by the game (in third person, or with the game's drawing of the hand changed).
     */
    private String handName() {
        if (!client.handLit()) {
            return NOT_LIT_HERE;
        }
        if (!client.depthLights().handLightmapDrawn()) {
            return "on, no light at the eye";
        }
        return client.depthLights().handSwaps() > 0 ? "lit" : "on, its lightmap unused";
    }

    /** The light detail, and which pixels the frame last lit was shaded at, or that another backend draws. */
    private String lightDetailName() {
        String detail = client.depthLights().lightDetail().word() + ", ";
        if (client.activeBackend() != client.depthLights()) {
            return detail + "for Luminel's own renderer only";
        }
        int spacing = client.depthLights().drawnSpacing();
        return detail + (spacing == 0 ? "no frame lit" : LightDetail.describe(spacing));
    }

    /**
     * Whether our renderer may shade only some pixels, and whether the last lit frame was or the device refused it: in
     * these words since they were all the setting had, as other mods' tests read them.
     */
    private String halfResolutionName() {
        String when = client.depthLights().lightDetail().halfWord();
        if (client.depthLights().halfRefused()) {
            return when + ", refused by the device";
        }
        return when + (client.depthLights().drewHalf() ? ", in use" : ", not in use");
    }

    /**
     * Whether art mods mark full-bright is left as drawn, and how many mods mark; or why not: off by the player, or not
     * kept where the lights are drawn now.
     */
    private String fullBrightName(LightStatus status) {
        if (!client.depthLights().fullBright()) {
            return OFF;
        }
        if (!status.keepsFullBright()) {
            return "not kept here";
        }
        int marking = client.registry().ownersMarkingFullBright();
        return "kept, " + (marking == 1 ? "1 mod marks" : marking + " mods mark");
    }

    /** Whether beams are drawn in the air, or why not: off by the player, or not where the lights are drawn now. */
    private String beamsName() {
        if (client.beamsDrawn()) {
            return ON;
        }
        return client.depthLights().beams() ? "not drawn here" : OFF;
    }

    /** Whether translucents are lit, or why not: off by the player, or not where the lights are drawn now. */
    private String translucentsName() {
        if (client.translucentsLit()) {
            return ON;
        }
        return client.depthLights().translucents() ? NOT_LIT_HERE : OFF;
    }
}
