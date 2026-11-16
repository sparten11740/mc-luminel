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
import dev.luminel.render.Shaping;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The client command for trying the library out, placing its lights through the public API as any mod would:
 * {@code /luminel light <colour> [reach] [intensity]} places a light where the player looks, {@code segment <colour>
 * [length] [reach]} a segment light lying on the face looked at and facing out of it, {@code grid <count> [spacing]
 * [reach]} many lights round the player for timing, {@code clear} takes them away, {@code shaping <mode>}
 * switches how the light is shaped until the game restarts, {@code backend <id>} holds the pick to one backend for
 * comparing them ({@code auto} lets it go), {@code shaderpacks draw|skip} draws the lights under a shader pack or
 * leaves them out under one until the game restarts, whatever the settings say, {@code shadows on|off} lets solid
 * blocks stop the lights or not until then, and {@code status} says what the API reports (which backend draws, how
 * many lights at most, which kinds, whether a shader pack is in use, whether shadows are drawn), how many lights there
 * are and what the pass costs. For mod authors, {@code lights [owner]} lists the lights nearest the camera and why each
 * is drawn or not, {@code owners} each mod's lights, and {@code debug on|off} draws the lights as lines in the world.
 * It is the same on every loader: each hands it the client command dispatcher of its own source type ({@code S}) and
 * how to answer one.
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
    /** The words that draw the lights under a shader pack, or leave them out under one. */
    private static final String DRAW = "draw";
    private static final String SKIP = "skip";
    /** The words that turn shadows on and off. */
    private static final String ON = "on";
    private static final String OFF = "off";

    private final LuminelClient client;
    private final Feedback<S> feedback;
    private final TestLights testLights = new TestLights();

    private LuminelCommand(LuminelClient client, Feedback<S> feedback) {
        this.client = client;
        this.feedback = feedback;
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

    /** The command's words and arguments, each running its part. */
    private LiteralArgumentBuilder<S> tree() {
        SuggestionProvider<S> colours =
            (context, builder) -> SharedSuggestionProvider.suggest(Colours.names(), builder);
        SuggestionProvider<S> shapings = (context, builder) -> SharedSuggestionProvider.suggest(
            Arrays.stream(Shaping.values()).map(shaping -> shaping.name().toLowerCase()), builder);
        SuggestionProvider<S> backends = (context, builder) -> SharedSuggestionProvider.suggest(
            Stream.concat(Stream.of(ClientConfig.AUTO), client.selector().ids().stream()), builder);
        SuggestionProvider<S> owners = (context, builder) -> SharedSuggestionProvider.suggest(
            Inspection.owners(client.registry()).stream().map(Inspection.OwnerRow::owner), builder);
        return literal(Luminel.MOD_ID)
            .then(literal("light")
                .then(argument("colour", StringArgumentType.word()).suggests(colours)
                    .executes(context -> light(context, DEFAULT_REACH, DEFAULT_INTENSITY))
                    .then(argument("reach", FloatArgumentType.floatArg(0.1F, Light.MAX_REACH))
                        .executes(context -> light(context, FloatArgumentType.getFloat(context, "reach"),
                            DEFAULT_INTENSITY))
                        .then(argument("intensity", FloatArgumentType.floatArg(0F, 1F))
                            .executes(context -> light(context, FloatArgumentType.getFloat(context, "reach"),
                                FloatArgumentType.getFloat(context, "intensity")))))))
            .then(literal("segment")
                .then(argument("colour", StringArgumentType.word()).suggests(colours)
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
            .then(literal("shaping")
                .then(argument("mode", StringArgumentType.word()).suggests(shapings)
                    .executes(this::shaping)))
            .then(literal("backend")
                .then(argument("id", StringArgumentType.word()).suggests(backends)
                    .executes(this::backend)))
            .then(literal("shaderpacks")
                .then(literal(DRAW).executes(context -> underShaderPacks(context, true)))
                .then(literal(SKIP).executes(context -> underShaderPacks(context, false))))
            .then(literal("shadows")
                .then(literal(ON).executes(context -> shadows(context, true)))
                .then(literal(OFF).executes(context -> shadows(context, false))))
            .then(literal("status").executes(this::status))
            .then(literal("lights").executes(context -> lights(context, null))
                .then(argument("owner", StringArgumentType.word()).suggests(owners)
                    .executes(context -> lights(context, StringArgumentType.getString(context, "owner")))))
            .then(literal("owners").executes(this::owners))
            .then(literal("debug")
                .then(literal(ON).executes(context -> debug(context, true)))
                .then(literal(OFF).executes(context -> debug(context, false))));
    }

    /** A literal word of the command, for this loader's source type. */
    private LiteralArgumentBuilder<S> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    /** An argument of the command, for this loader's source type. */
    private <T> RequiredArgumentBuilder<S, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    private int light(CommandContext<S> context, float reach, float intensity) {
        String word = StringArgumentType.getString(context, "colour");
        int rgb = colour(context, word);
        if (rgb < 0) {
            return 0;
        }
        Vec3 at = lookedAt(OFF_FACE);
        testLights.add(PointLight.at(at.x, at.y, at.z).colour(rgb).reach(reach).intensity(intensity));
        feedback.success(context.getSource(), Component.literal(String.format(Locale.ROOT,
            "Light %s, reach %.1f, at %.1f %.1f %.1f", word, reach, at.x, at.y, at.z)));
        return 1;
    }

    /** Places a segment light centred where the player looks, lying on the face looked at and facing out of it. */
    private int segment(CommandContext<S> context, float length, float reach) {
        String word = StringArgumentType.getString(context, "colour");
        int rgb = colour(context, word);
        if (rgb < 0) {
            return 0;
        }
        Vec3 centre = lookedAt(SEGMENT_OFF_FACE);
        Direction face = faceLookedAt();
        Vec3 half = alongFace(face).scale(length / 2.0);
        SegmentLight segment = SegmentLight.between(centre.x - half.x, centre.y - half.y, centre.z - half.z,
            centre.x + half.x, centre.y + half.y, centre.z + half.z).colour(rgb).reach(reach);
        testLights.add(face == null ? segment : segment.facing(face.getStepX(), face.getStepY(), face.getStepZ()));
        feedback.success(context.getSource(), Component.literal(String.format(Locale.ROOT,
            "Segment %s, %.1f long, reach %.1f%s", word, length, reach,
            face == null ? "" : ", facing " + face.name().toLowerCase())));
        return 1;
    }

    /** The colour of that word, or -1, the player told so, when it names none. */
    private int colour(CommandContext<S> context, String word) {
        int rgb = Colours.parse(word);
        if (rgb < 0) {
            feedback.failure(context.getSource(), Component.literal("No colour called " + word + ": a name ("
                + String.join(", ", Colours.names()) + ") or rrggbb"));
        }
        return rgb;
    }

    /** Where the player looks: {@code offFace} blocks off the face of the block under the crosshair, or ahead when
     * there is none. */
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

    /**
     * The way a test segment runs, of unit length: level along a wall looked at, or across the player's view on a
     * floor, a ceiling or nothing.
     */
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
        LightGrid.round(eye, count, spacing, reach).forEach(testLights::add);
        feedback.success(context.getSource(), Component.literal(count + " lights in a grid, " + spacing
            + " blocks apart"));
        return count;
    }

    private int clear(CommandContext<S> context) {
        int cleared = testLights.clear();
        feedback.success(context.getSource(), Component.literal("Cleared " + cleared + " test lights"));
        return cleared;
    }

    private int shaping(CommandContext<S> context) {
        String name = StringArgumentType.getString(context, "mode");
        Shaping shaping = Shaping.byName(name);
        if (shaping == null) {
            feedback.failure(context.getSource(), Component.literal("No shaping called " + name
                + ": additive, scene or hue"));
            return 0;
        }
        client.shaping().set(shaping);
        feedback.success(context.getSource(), Component.literal("Shaping " + shaping.name().toLowerCase()));
        return 1;
    }

    /**
     * Holds the pick to the backend with that id, so that the same lights can be seen drawn by each in turn, or lets it
     * go back to the order of preference with {@code auto}.
     */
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

    /**
     * Draws the lights under a shader pack, over its finished picture, or leaves them out under one, until the game
     * restarts, so the same scene can be seen both ways under the same pack.
     */
    private int underShaderPacks(CommandContext<S> context, boolean draw) {
        client.selector().drawUnderShaderPacks(draw);
        feedback.success(context.getSource(), Component.literal(draw
            ? "Lights drawn under shader packs, over the pack's picture"
            : "No light drawn under shader packs; mods keep their own fallbacks there"));
        return 1;
    }

    /**
     * Lets solid blocks stop the lights of the groups that ask, or not, until the game restarts, so the same scene can
     * be seen both ways.
     */
    private int shadows(CommandContext<S> context, boolean on) {
        client.shadows(on);
        boolean drawn = client.activeBackend().drawsShadows();
        feedback.success(context.getSource(), Component.literal(on
            ? "Shadows on" + (drawn ? "" : ", though the backend drawing cannot draw them")
            : "Shadows off: light passes walls to its reach"));
        return 1;
    }

    private int status(CommandContext<S> context) {
        LightStatus status = LuminelApi.status();
        String kinds = status.kinds().stream().map(Class::getSimpleName).sorted().collect(Collectors.joining(", "));
        String message = String.format(Locale.ROOT, "Backend %s%s, %s, at most %d lights (%s); %d placed"
            + " (%d by this command), shaping %s, Iris %s, lights under shader packs %s, shadows %s, standing in %s",
            status.backend(),
            client.selector().held() == null ? "" : " (held)", status.drawing() ? "drawing" : "not drawing",
            status.maxLights(), kinds, client.registry().count(), testLights.count(),
            client.shaping().current().name().toLowerCase(),
            client.iris().present() ? (status.shaderPack() ? "pack in use" : "no pack") : "absent",
            client.selector().drawsUnderShaderPacks() ? "drawn" : "skipped", shadowsName(status),
            status.standIns() ? client.standInsSummary() : "not drawn by this backend");
        feedback.success(context.getSource(), Component.literal(message));
        String report = client.activeBackend().report();
        if (report != null) {
            feedback.success(context.getSource(), Component.literal(report));
        }
        return 1;
    }

    /** Lists the lights nearest the camera, of one mod or of every mod for null, and why each is drawn or not. */
    private int lights(CommandContext<S> context, String owner) {
        DebugReport.lights(client, owner).forEach(line -> feedback.success(context.getSource(), line));
        return 1;
    }

    /** Lists each mod's lights: placed, drawn, waiting for shadows, standing in, refused past the cap. */
    private int owners(CommandContext<S> context) {
        DebugReport.owners(client).forEach(line -> feedback.success(context.getSource(), line));
        return 1;
    }

    /** Draws the lights near the camera as lines in the world, or stops, until the game restarts. */
    private int debug(CommandContext<S> context, boolean on) {
        client.debug().on(on);
        feedback.success(context.getSource(), Component.literal(on
            ? "Debug overlay on: green drawn, yellow past the cap, aqua waiting for shadows, red not drawn"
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
}
