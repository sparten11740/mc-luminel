package dev.luminel.platform.neoforge.mixin;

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
//? if <26.3 {
import it.unimi.dsi.fastutil.longs.LongSets;
//?} else {
/*import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.client.renderer.state.level.TransientBlockRenderState;
*///?}

/**
 * Gives Luminel what the level renderer keeps of the frame it draws ({@link LevelDraws}): the sections it draws, the
 * gizmos it gathers and the blocks a piston has just moved, which it keeps to itself. Not required: should a field
 * change, the second pass is drawn in every frame, as before.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin implements LevelDraws {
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
