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
import dev.luminel.api.Lights;
import dev.luminel.api.PointLight;
import dev.luminel.render.Shaping;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The client command for trying the library out: {@code /luminel light <colour> [radius] [brightness]} places a
 * light where the player looks, {@code grid <count> [spacing] [radius]} places many round the player for timing,
 * {@code clear} takes them away, {@code shaping <mode>} switches how the light is shaped, and {@code status} says which
 * backend draws, how many lights there are, what the pass costs and whether a shader pack is in use. It is the same on
 * every loader: each hands it the client command dispatcher of its own source type ({@code S}) and how to answer one.
 */
public final class LuminelCommand<S> {
    /** How far off the face looked at a light is placed, in blocks, so it is not inside the surface it lights. */
    private static final double OFF_FACE = 0.5;
    /** How far ahead a light is placed when the player looks at nothing, in blocks. */
    private static final double AHEAD = 4.0;
    /** A test light's reach and strength unless asked for otherwise. */
    private static final float DEFAULT_RADIUS = 8F;
    private static final float DEFAULT_BRIGHTNESS = 1F;
    /** The grid's spacing between lights, in blocks; its lights hang at the player's eye height. */
    private static final float DEFAULT_SPACING = 4F;
    /** The hues the grid cycles through, so its lights are told apart. */
    private static final String[] GRID_COLOURS = {"red", "green", "blue", "yellow", "cyan", "magenta", "white"};
    /** The most lights the grid places at once. */
    private static final int MOST_GRID_LIGHTS = 1024;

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
        return literal(Luminel.MOD_ID)
            .then(literal("light")
                .then(argument("colour", StringArgumentType.word()).suggests(colours)
                    .executes(context -> light(context, DEFAULT_RADIUS, DEFAULT_BRIGHTNESS))
                    .then(argument("radius", FloatArgumentType.floatArg(0.1F))
                        .executes(context -> light(context, FloatArgumentType.getFloat(context, "radius"),
                            DEFAULT_BRIGHTNESS))
                        .then(argument("brightness", FloatArgumentType.floatArg(0F))
                            .executes(context -> light(context, FloatArgumentType.getFloat(context, "radius"),
                                FloatArgumentType.getFloat(context, "brightness")))))))
            .then(literal("grid")
                .then(argument("count", IntegerArgumentType.integer(1, MOST_GRID_LIGHTS))
                    .executes(context -> grid(context, DEFAULT_SPACING, DEFAULT_RADIUS))
                    .then(argument("spacing", FloatArgumentType.floatArg(0.5F))
                        .executes(context -> grid(context, FloatArgumentType.getFloat(context, "spacing"),
                            DEFAULT_RADIUS))
                        .then(argument("radius", FloatArgumentType.floatArg(0.1F))
                            .executes(context -> grid(context, FloatArgumentType.getFloat(context, "spacing"),
                                FloatArgumentType.getFloat(context, "radius")))))))
            .then(literal("clear").executes(this::clear))
            .then(literal("shaping")
                .then(argument("mode", StringArgumentType.word()).suggests(shapings)
                    .executes(this::shaping)))
            .then(literal("status").executes(this::status));
    }

    /** A literal word of the command, for this loader's source type. */
    private LiteralArgumentBuilder<S> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    /** An argument of the command, for this loader's source type. */
    private <T> RequiredArgumentBuilder<S, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    private int light(CommandContext<S> context, float radius, float brightness) {
        String word = StringArgumentType.getString(context, "colour");
        int rgb = Colours.parse(word);
        if (rgb < 0) {
            feedback.failure(context.getSource(), Component.literal("No colour called " + word + ": a name ("
                + String.join(", ", Colours.names()) + ") or rrggbb"));
            return 0;
        }
        Vec3 at = lookedAt();
        PointLight light = new PointLight(at.x, at.y, at.z, Colours.red(rgb), Colours.green(rgb), Colours.blue(rgb),
            radius, brightness);
        testLights.add(light);
        feedback.success(context.getSource(), Component.literal(String.format(
            "Light %s, radius %.1f, at %.1f %.1f %.1f", word, radius, at.x, at.y, at.z)));
        return 1;
    }

    /** Where the player looks: just off the face of the block under the crosshair, or ahead when there is none. */
    private static Vec3 lookedAt() {
        Minecraft minecraft = Minecraft.getInstance();
        HitResult hit = minecraft.hitResult;
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            Direction face = blockHit.getDirection();
            return blockHit.getLocation().add(face.getStepX() * OFF_FACE, face.getStepY() * OFF_FACE,
                face.getStepZ() * OFF_FACE);
        }
        LocalPlayer player = minecraft.player;
        Vec3 look = player.getLookAngle();
        return player.getEyePosition().add(look.x * AHEAD, look.y * AHEAD, look.z * AHEAD);
    }

    /** Places a square grid of about {@code count} lights round the player, for timing the pass. */
    private int grid(CommandContext<S> context, float spacing, float radius) {
        int count = IntegerArgumentType.getInteger(context, "count");
        int side = (int) Math.ceil(Math.sqrt(count));
        Vec3 centre = Minecraft.getInstance().player.getEyePosition();
        double origin = -(side - 1) * spacing / 2.0;
        for (int i = 0; i < count; i++) {
            int rgb = Colours.parse(GRID_COLOURS[i % GRID_COLOURS.length]);
            double x = centre.x + origin + (i % side) * spacing;
            double z = centre.z + origin + (i / side) * spacing;
            testLights.add(new PointLight(x, centre.y, z, Colours.red(rgb),
                Colours.green(rgb), Colours.blue(rgb), radius, DEFAULT_BRIGHTNESS));
        }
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

    private int status(CommandContext<S> context) {
        String message = String.format("Backend %s, %d lights (%d from this command), shaping %s, Iris %s",
            Lights.activeBackend().name(), Lights.count(), testLights.count(),
            client.shaping().current().name().toLowerCase(),
            client.iris().present() ? (client.iris().shaderPackInUse() ? "pack in use" : "no pack") : "absent");
        feedback.success(context.getSource(), Component.literal(message));
        String report = Lights.activeBackend().report();
        if (report != null) {
            feedback.success(context.getSource(), Component.literal(report));
        }
        return 1;
    }
}
