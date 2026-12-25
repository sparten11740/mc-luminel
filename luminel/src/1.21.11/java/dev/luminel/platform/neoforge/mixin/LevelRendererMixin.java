package dev.luminel.platform.neoforge.mixin;

import dev.luminel.StartedClient;
import dev.luminel.render.LevelDraws;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.gizmos.SimpleGizmoCollector;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
//? if <26.3 {
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.framegraph.FramePass;
import it.unimi.dsi.fastutil.longs.LongSets;
import net.minecraft.client.renderer.LevelTargetBundle;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
//?} else {
/*import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.client.renderer.state.level.TransientBlockRenderState;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
*///?}

/**
 * Gives Luminel what the level renderer keeps of the frame it draws ({@link LevelDraws}): the sections it draws, the
 * gizmos it gathers and the blocks a piston has just moved, which it keeps to itself. Not required: should a field
 * change, the second pass is drawn in every frame, as before.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin implements LevelDraws {
    /** What draws the gizmos on top of everything, in every frame before 26.3, and from it only in one with any. */
    //? if <26.2 {
    private static final String ON_TOP = "addLateDebugPass";
    //?} else if <26.3 {
    /*private static final String ON_TOP = "addAlwaysOnTopPass";
    *///?} else
    /*private static final String ON_TOP = "executeAlwaysOnTop";*/
    @Shadow
    @Final
    private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;
    //? if <26.2 {
    @Shadow
    @Final
    private SimpleGizmoCollector collectedGizmos;
    //?} else {
    /*@Shadow
    @Final
    private SimpleGizmoCollector renderThreadGizmos;
    *///?}
    //? if >=26.3 {
    /*@Shadow
    @Final
    private Long2ObjectLinkedOpenHashMap<TransientBlockRenderState> transientBlocks;
    *///?}

    //? if <26.3 {
    @Shadow
    @Final
    private LevelTargetBundle targets;

    /**
     * Has what Luminel shows in the air drawn in a pass of its own before that of the gizmos on top of everything, for
     * which the game empties the main depth.
     */
    @ModifyVariable(method = ON_TOP, require = 0, argsOnly = true, at = @At("HEAD"))
    private FrameGraphBuilder luminel$beforeOnTop(FrameGraphBuilder frame) {
        if (StartedClient.drawsInAir()) {
            FramePass pass = frame.addPass("luminel_air");
            targets.main = pass.readsAndWrites(targets.main);
            pass.executes(StartedClient::beforeOnTop);
        }
        return frame;
    }
    //?} else {
    /*@Inject(method = ON_TOP, require = 0, at = @At("HEAD"))
    private void luminel$beforeOnTop(CallbackInfo callback) {
        StartedClient.beforeOnTop();
    }
    *///?}

    @Override
    public List<SectionRenderDispatcher.RenderSection> luminel$visibleSections() {
        return visibleSections;
    }

    @Override
    public SimpleGizmoCollector luminel$gizmos() {
        //? if <26.2
        return collectedGizmos;
        //? if >=26.2
        /*return renderThreadGizmos;*/
    }

    @Override
    public LongSet luminel$movedBlocks() {
        //? if <26.3
        return LongSets.EMPTY_SET;
        //? if >=26.3
        /*return transientBlocks.keySet();*/
    }
}
