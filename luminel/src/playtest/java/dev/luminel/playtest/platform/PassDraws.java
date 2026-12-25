//? if fabric && >=26.4 {
/*package dev.luminel.playtest.platform;

import dev.blockpilot.api.BlockpilotApi;
import dev.blockpilot.api.CommandSpec;
import dev.blockpilot.api.Fields;
import dev.blockpilot.api.Result;
import dev.luminel.Luminel;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderPassRenderContext;

/^* Another mod using the render pass Fabric API hands it, at each moment that comes once Luminel may have drawn. ^/
public final class PassDraws {
    /^* What came of the last use at each moment since asked: open, or why it could not be used. ^/
    private static final Map<String, String> SAID = new TreeMap<>();
    private static boolean asked;

    private PassDraws() {
    }

    public static void register(String group) {
        LevelRenderEvents.AFTER_TRANSLUCENT_FEATURES.register(context -> use("features", context));
        LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(context -> use("before_terrain", context));
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(context -> use("after_terrain", context));
        LevelRenderEvents.END_MAIN.register(context -> use("end_main", context));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("passes", (context, args) -> said())
            .group(group)
            .help("whether the render pass Fabric API hands other mods was open at each moment since last asked")
            .example("luminel:passes"));
    }

    private static Result said() {
        Fields said = new Fields();
        SAID.forEach(said::put);
        SAID.clear();
        asked = true;
        return Result.ok(said);
    }

    private static void use(String moment, LevelRenderPassRenderContext context) {
        if (!asked) {
            return;
        }
        try {
            context.renderPass().pushDebugGroup(() -> "Another mod");
            context.renderPass().popDebugGroup();
            SAID.put(moment, "open");
        } catch (IllegalStateException e) {
            SAID.put(moment, e.getMessage());
        }
    }
}
*///?}
