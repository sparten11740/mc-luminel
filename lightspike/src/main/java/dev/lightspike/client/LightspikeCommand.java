package dev.lightspike.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.lightspike.Lightspike;
import dev.lightspike.LightspikeClient;
import dev.lightspike.api.Lights;
import dev.lightspike.api.PointLight;
import dev.lightspike.render.Shaping;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * The client command for trying the library out: {@code /lightspike light <colour> [radius] [brightness]} places a
 * light where the player looks, {@code grid <count> [spacing] [radius]} places many round the player for timing,
 * {@code clear} takes them away, {@code shaping <mode>} switches how the light is shaped, and {@code status} says which
 * backend draws, how many lights there are, what the pass costs and whether a shader pack is in use.
 */
public final class LightspikeCommand {
    /** How far off the face looked at a light is placed, in blocks, so it is not inside the surface it lights. */
    private static final double OFF_FACE = 0.5;
    /** How far ahead a light is placed when the player looks at nothing, in blocks. */
    private static final double AHEAD = 4.0;
    /** A test light's reach and strength unless asked for otherwise. */
    private static final float DEFAULT_RADIUS = 8F;
    private static final float DEFAULT_BRIGHTNESS = 1F;
    /** The grid's spacing between lights, in blocks; its lights hang at the camera's height. */
    private static final float DEFAULT_SPACING = 4F;
    /** The hues the grid cycles through, so its lights are told apart. */
    private static final String[] GRID_COLOURS = {"red", "green", "blue", "yellow", "cyan", "magenta", "white"};
    /** The most lights the grid places at once. */
    private static final int MOST_GRID_LIGHTS = 1024;

    private final LightspikeClient client;
    private final TestLights testLights = new TestLights();

    private LightspikeCommand(LightspikeClient client) {
        this.client = client;
    }

    /** Adds the command to the client's dispatcher. */
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, LightspikeClient client) {
        LightspikeCommand command = new LightspikeCommand(client);
        SuggestionProvider<CommandSourceStack> colours =
            (context, builder) -> SharedSuggestionProvider.suggest(Colours.names(), builder);
        SuggestionProvider<CommandSourceStack> shapings = (context, builder) -> SharedSuggestionProvider.suggest(
            Arrays.stream(Shaping.values()).map(shaping -> shaping.name().toLowerCase()), builder);
        dispatcher.register(Commands.literal(Lightspike.MOD_ID)
            .then(Commands.literal("light")
                .then(Commands.argument("colour", StringArgumentType.word()).suggests(colours)
                    .executes(context -> command.light(context, DEFAULT_RADIUS, DEFAULT_BRIGHTNESS))
                    .then(Commands.argument("radius", FloatArgumentType.floatArg(0.1F))
                        .executes(context -> command.light(context, FloatArgumentType.getFloat(context, "radius"),
                            DEFAULT_BRIGHTNESS))
                        .then(Commands.argument("brightness", FloatArgumentType.floatArg(0F))
                            .executes(context -> command.light(context, FloatArgumentType.getFloat(context, "radius"),
                                FloatArgumentType.getFloat(context, "brightness")))))))
            .then(Commands.literal("grid")
                .then(Commands.argument("count", IntegerArgumentType.integer(1, MOST_GRID_LIGHTS))
                    .executes(context -> command.grid(context, DEFAULT_SPACING, DEFAULT_RADIUS))
                    .then(Commands.argument("spacing", FloatArgumentType.floatArg(0.5F))
                        .executes(context -> command.grid(context, FloatArgumentType.getFloat(context, "spacing"),
                            DEFAULT_RADIUS))
                        .then(Commands.argument("radius", FloatArgumentType.floatArg(0.1F))
                            .executes(context -> command.grid(context, FloatArgumentType.getFloat(context, "spacing"),
                                FloatArgumentType.getFloat(context, "radius")))))))
            .then(Commands.literal("clear").executes(command::clear))
            .then(Commands.literal("shaping")
                .then(Commands.argument("mode", StringArgumentType.word()).suggests(shapings)
                    .executes(command::shaping)))
            .then(Commands.literal("status").executes(command::status)));
    }

    private int light(CommandContext<CommandSourceStack> context, float radius, float brightness) {
        String word = StringArgumentType.getString(context, "colour");
        int rgb = Colours.parse(word);
        if (rgb < 0) {
            context.getSource().sendFailure(Component.literal("No colour called " + word + ": a name ("
                + String.join(", ", Colours.names()) + ") or rrggbb"));
            return 0;
        }
        Vec3 at = lookedAt();
        PointLight light = new PointLight(at.x, at.y, at.z, Colours.red(rgb), Colours.green(rgb), Colours.blue(rgb),
            radius, brightness);
        testLights.add(light);
        context.getSource().sendSuccess(() -> Component.literal(String.format(
            "Light %s, radius %.1f, at %.1f %.1f %.1f", word, radius, at.x, at.y, at.z)), false);
        return 1;
    }

    /** Where the player looks: just off the face of the block under the crosshair, or ahead when there is none. */
    private static Vec3 lookedAt() {
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 eye = minecraft.gameRenderer.getMainCamera().position();
        HitResult hit = minecraft.hitResult;
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            Direction face = blockHit.getDirection();
            return blockHit.getLocation().add(face.getStepX() * OFF_FACE, face.getStepY() * OFF_FACE,
                face.getStepZ() * OFF_FACE);
        }
        Vector3fc look = minecraft.gameRenderer.getMainCamera().forwardVector();
        return eye.add(look.x() * AHEAD, look.y() * AHEAD, look.z() * AHEAD);
    }

    /** Places a square grid of about {@code count} lights round the player, for timing the pass. */
    private int grid(CommandContext<CommandSourceStack> context, float spacing, float radius) {
        int count = IntegerArgumentType.getInteger(context, "count");
        int side = (int) Math.ceil(Math.sqrt(count));
        Vec3 centre = Minecraft.getInstance().gameRenderer.getMainCamera().position();
        double origin = -(side - 1) * spacing / 2.0;
        for (int i = 0; i < count; i++) {
            int rgb = Colours.parse(GRID_COLOURS[i % GRID_COLOURS.length]);
            double x = centre.x + origin + (i % side) * spacing;
            double z = centre.z + origin + (i / side) * spacing;
            testLights.add(new PointLight(x, centre.y, z, Colours.red(rgb),
                Colours.green(rgb), Colours.blue(rgb), radius, DEFAULT_BRIGHTNESS));
        }
        context.getSource().sendSuccess(() -> Component.literal(count + " lights in a grid, " + spacing
            + " blocks apart"), false);
        return count;
    }

    private int clear(CommandContext<CommandSourceStack> context) {
        int cleared = testLights.clear();
        context.getSource().sendSuccess(() -> Component.literal("Cleared " + cleared + " test lights"), false);
        return cleared;
    }

    private int shaping(CommandContext<CommandSourceStack> context) {
        String name = StringArgumentType.getString(context, "mode");
        Shaping shaping = Shaping.byName(name);
        if (shaping == null) {
            context.getSource().sendFailure(Component.literal("No shaping called " + name
                + ": additive, scene or hue"));
            return 0;
        }
        client.shaping().set(shaping);
        context.getSource().sendSuccess(() -> Component.literal("Shaping " + shaping.name().toLowerCase()), false);
        return 1;
    }

    private int status(CommandContext<CommandSourceStack> context) {
        String message = String.format("Backend %s, %d lights (%d from this command), shaping %s, Iris %s",
            Lights.activeBackend().name(), Lights.count(), testLights.count(),
            client.shaping().current().name().toLowerCase(),
            client.iris().present() ? (client.iris().shaderPackInUse() ? "pack in use" : "no pack") : "absent");
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        String report = Lights.activeBackend().report();
        if (report != null) {
            context.getSource().sendSuccess(() -> Component.literal(report), false);
        }
        return 1;
    }
}
