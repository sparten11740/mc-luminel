package dev.luminel.playtest;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.blockpilot.api.Args;
import dev.blockpilot.api.BlockpilotApi;
import dev.blockpilot.api.CommandException;
import dev.blockpilot.api.CommandSpec;
import dev.blockpilot.api.Fields;
import dev.blockpilot.api.Result;
import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.render.PassTiming;
import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;

/** The display a depth benchmark measures, and a repeatable lightmap for its paused screenshots. */
final class DepthCapture {
    private final LuminelClient client;
    /** The frames being clocked, or null. */
    private FrameClock clock;

    private DepthCapture(LuminelClient client) {
        this.client = client;
    }

    /** Registers the commands. */
    static void register(String group, LuminelClient client) {
        DepthCapture capture = new DepthCapture(client);
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("display", (context, args) -> display())
            .group(group)
            .help("the main target in pixels and the OpenGL driver, after luminel:window has settled")
            .field("width", "target width in pixels")
            .field("height", "target height in pixels")
            .field("renderer", "OpenGL renderer")
            .field("version", "OpenGL version")
            .example("luminel:display"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("steady", (context, args) -> steady())
            .group(group)
            .help("while paused, redraw the lightmap without random block light flicker until ticks resume")
            .example("luminel:steady"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("forgettimes", (context, args) -> capture.forget())
            .group(group)
            .help("forget the light passes' GPU times, so the status's next pass time covers only later frames")
            .example("luminel:forgettimes"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("frameclock", (context, args) -> capture.clock(args))
            .group(group)
            .keyword("op", "start", "stop")
            .help("from the next frame clocks each frame by the wall clock, with the light pass's GPU timer stopped"
                + " till the next status, in place of any luminel:work or luminel:watch: on macOS a timer query makes"
                + " a frame wait for the GPU; stop answers the frames and their times")
            .field("frames", "the frames clocked, at most 10000")
            .field("avg_ms", "the frames' average time in milliseconds")
            .field("p95_ms", "the 95th percentile of their times")
            .field("max_ms", "the longest frame's time")
            .example("luminel:frameclock start"));
    }

    private static Result display() throws CommandException {
        //? if <26.2 {
        RenderTarget target = Minecraft.getInstance().getMainRenderTarget();
        //?} else
        /*RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();*/
        if (PlayTestCommands.glWindow() == 0L) {
            throw new CommandException("no_gl", "an OpenGL device");
        }
        return Result.ok(new Fields().put("width", target.width).put("height", target.height)
            .put("renderer", GL11.glGetString(GL11.GL_RENDERER)).put("version", GL11.glGetString(GL11.GL_VERSION)));
    }

    /** The next frame rebuilds the lightmap. No change to ticking or the renderer is needed. */
    private static Result steady() throws CommandException {
        Minecraft game = Minecraft.getInstance();
        if (!game.isPaused()) {
            throw new CommandException("not_paused", "pause the game first");
        }
        try {
            //? if <26.1 {
            Object light = game.gameRenderer.lightTexture();
            field(light, "blockLightRedFlicker").setFloat(light, 0F);
            field(light, "updateLightTexture").setBoolean(light, true);
            //?} else {
            /*Object light = field(game.gameRenderer, "lightmapRenderStateExtractor").get(game.gameRenderer);
            field(light, "blockLightFlicker").setFloat(light, 0F);
            field(light, "needsUpdate").setBoolean(light, true);
            *///?}
        } catch (ReflectiveOperationException e) {
            throw new CommandException("lightmap", e.toString());
        }
        return Result.ok(new Fields());
    }

    private Result forget() {
        client.depthLights().forgetPassTimes();
        return Result.ok(new Fields());
    }

    private Result clock(Args args) {
        if (args.word("op").equals("start")) {
            PassTiming.GAME.stopReading();
            clock = new FrameClock();
            client.watchFrames(clock);
            return Result.ok(new Fields().put("frames", 0));
        }
        client.watchFrames(null);
        Fields summary = clock == null ? new Fields().put("frames", 0) : clock.summary();
        clock = null;
        return Result.ok(summary);
    }

    private static Field field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
