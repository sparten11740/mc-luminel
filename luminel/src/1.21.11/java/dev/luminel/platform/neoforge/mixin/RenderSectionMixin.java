package dev.luminel.platform.neoforge.mixin;

import dev.luminel.StartedClient;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//? if <26.1 {
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//?} else {
/*import net.minecraft.client.renderer.chunk.SectionMesh;
*///?}

/**
 * Hands the client ({@link StartedClient}) each section of the terrain the game begins to build again and each whose
 * built mesh it swaps in, on whichever thread, which no NeoForge event does, so the game light textures take a change
 * as the terrain shows it. Not required: should a method change, they take it a frame later, as with no swap seen.
 */
@Mixin(SectionRenderDispatcher.RenderSection.class)
abstract class RenderSectionMixin {
    /** The method beginning a section's build: from 26.2 NeoForge's own form, which the game's calls. */
    //? if <26.2 {
    private static final String BUILDING = "createCompileTask";
    //?} else {
    /*private static final String BUILDING = "createCompileTask("
        + "Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;Ljava/util/List;)"
        + "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection$SectionTask;";
    *///?}

    @Inject(method = BUILDING, require = 0, at = @At("RETURN"))
    private void luminel$building(CallbackInfoReturnable<?> callback) {
        long section = ((SectionRenderDispatcher.RenderSection) (Object) this).getSectionNode();
        StartedClient.terrainBuilding(SectionPos.x(section), SectionPos.y(section), SectionPos.z(section));
    }

    @Inject(method = "setSectionMesh", require = 0, at = @At("TAIL"))
    //? if <26.1 {
    private void luminel$shown(CallbackInfo callback) {
    //?} else
    /*private void luminel$shown(CallbackInfoReturnable<SectionMesh> callback) {*/
        long section = ((SectionRenderDispatcher.RenderSection) (Object) this).getSectionNode();
        StartedClient.terrainShown(SectionPos.x(section), SectionPos.y(section), SectionPos.z(section));
    }
}
