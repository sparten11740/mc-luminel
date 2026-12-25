//? if >=26.3 {
/*package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.luminel.Luminel;
import java.util.List;
import java.util.Map;

/^*
 * On 26.3 optional pipelines may be missing after a successful reload. Check the installed cache without
 * compiling on a draw, and skip the whole group if any of its passes would read an unwritten target.
 ^/
public final class LoadedPipelines {
    private static Cache active;
    private static boolean warned;

    private LoadedPipelines() {
    }

    /^* The game's cache as opened by the loader, with no fallback or compilation on a miss. ^/
    public interface Cache {
        Map<?, ?> luminel$builds();
    }

    /^* Forget the previous builds even if the new cache cannot be inspected. ^/
    public static void install(Object cache) {
        active = cache instanceof Cache loaded ? loaded : null;
        if (active != null) {
            LatePipelines.loaded();
        }
        //? if <26.4 {
        LatePipelines.PROGRAMS.forget(LatePipelines.taken, LoadedPipelines::has);
        //?}
    }

    static Cache active() {
        return active;
    }

    static boolean has(RenderPipeline pipeline) {
        if (active == null && !warned) {
            warned = true;
            Luminel.LOGGER.warn("The game pipeline cache is unavailable. Luminel will skip its optional draws.");
        }
        return active != null && active.luminel$builds().get(pipeline) != null;
    }

    static boolean hasAll(List<RenderPipeline> group) {
        for (RenderPipeline pipeline : group) {
            if (!has(pipeline)) {
                return false;
            }
        }
        return true;
    }

    /^* Select a complete second pass before drawing any of it, falling back to full resolution where possible. ^/
    static List<RenderPipeline> translucents(DepthGpu.VolumeRead reads, boolean half) {
        if (half) {
            List<RenderPipeline> group = LightPipelines.translucentHalf(reads);
            if (hasAll(group)) {
                return group;
            }
        }
        RenderPipeline whole = LightPipelines.translucents(reads);
        return has(whole) ? List.of(whole) : List.of();
    }
}
*///?}
