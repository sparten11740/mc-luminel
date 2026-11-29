package dev.luminel.render;

import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.world.phys.AABB;

/**
 * Whether translucent terrain lies within the lights' reach in a frame on 1.21.1, read from the sections the game is
 * about to draw its translucent layer of, which the loaders' mixins hand over at that moment. The depth is copied then
 * and the second pass drawn as that layer ends (NeoForge's listener first of all at its stage, Fabric's mixin right
 * after the layer's draw), so what lies between is the layer's draw: the terrain, and the ships Sable draws inside
 * it, which the renderer asks Sable of. Flywheel draws nothing in that layer, Create without it flushes before the
 * layer begins, Veil's own layers come after the stage, and tripwire after the pass.
 */
public final class TranslucentTerrain {
    /** The sections the game draws this frame, as its renderer keeps them; null until first handed over. */
    private static List<SectionRenderDispatcher.RenderSection> visible;

    private TranslucentTerrain() {
    }

    /** Notes the sections the game is about to draw the translucent layer of, as its renderer keeps them. */
    public static void drawing(List<SectionRenderDispatcher.RenderSection> sections) {
        visible = sections;
    }

    /**
     * Whether a section about to be drawn holds translucent terrain within the lights' reach; true while the sections
     * cannot tell, none being known or none of them compiled, as a renderer drawing the terrain in the game's place may
     * leave the list empty or its sections never built.
     */
    static boolean near(Reaches reaches) {
        if (visible == null) {
            return true;
        }
        boolean compiled = false;
        for (SectionRenderDispatcher.RenderSection section : visible) {
            SectionRenderDispatcher.CompiledSection layers = section.getCompiled();
            compiled |= !layers.hasNoRenderableLayers();
            AABB box = section.getBoundingBox();
            if (!layers.isEmpty(RenderType.translucent())
                && reaches.meet(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)) {
                return true;
            }
        }
        return !compiled;
    }
}
