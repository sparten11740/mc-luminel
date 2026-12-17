package dev.luminel.platform.fabric.mixin;

import dev.luminel.StartedClient;
//? if >=1.21.1 {
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
//?} else
/*import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;*/
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hands the client ({@link StartedClient}) each section of the terrain the game begins to build again and each whose
 * built mesh it swaps in, on whichever thread, which no Fabric event does, so the game light textures take a change
 * as the terrain shows it. Not required: should a method change, they take it a frame later, as with no swap seen.
 */
//? if >=1.21.1 {
@Mixin(SectionRenderDispatcher.RenderSection.class)
//?} else {
/*@Mixin(ChunkRenderDispatcher.RenderChunk.class)
*///?}
abstract class RenderSectionMixin {
    @Inject(method = "createCompileTask", require = 0, at = @At("RETURN"))
    private void luminel$building(CallbackInfoReturnable<?> callback) {
        //? if >=1.21.1 {
        BlockPos origin = ((SectionRenderDispatcher.RenderSection) (Object) this).getOrigin();
        //?} else {
        /*BlockPos origin = ((ChunkRenderDispatcher.RenderChunk) (Object) this).getOrigin();
        *///?}
        StartedClient.terrainBuilding(SectionPos.blockToSectionCoord(origin.getX()),
            SectionPos.blockToSectionCoord(origin.getY()), SectionPos.blockToSectionCoord(origin.getZ()));
    }

    //? if >=1.21.1 {
    @Inject(method = "setCompiled", require = 0, at = @At("TAIL"))
    private void luminel$shown(CallbackInfo callback) {
        BlockPos origin = ((SectionRenderDispatcher.RenderSection) (Object) this).getOrigin();
        StartedClient.terrainShown(SectionPos.blockToSectionCoord(origin.getX()),
            SectionPos.blockToSectionCoord(origin.getY()), SectionPos.blockToSectionCoord(origin.getZ()));
    }
    //?}
}
