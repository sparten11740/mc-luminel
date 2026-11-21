package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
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
     * Whether a section about to be drawn holds translucent terrain within the box a light reaches through, each lying
     * in reach (least x, y and z, then most); true while the sections cannot tell, none being known or none of them
     * compiled, as a renderer drawing the terrain in the game's place may leave the list empty or its sections never
     * built.
     */
    static boolean near(List<? extends DrawnLight> lights, double[] reach) {
        if (visible == null || lights.isEmpty()) {
            return true;
        }
        AABB all = new AABB(reach[0], reach[1], reach[2], reach[3], reach[4], reach[5]);
        AABB[] reaches = new AABB[lights.size()];
        for (int at = 0; at < reaches.length; at++) {
            reaches[at] = reached(lights.get(at));
        }
        boolean compiled = false;
        for (SectionRenderDispatcher.RenderSection section : visible) {
            SectionRenderDispatcher.CompiledSection layers = section.getCompiled();
            if (!compiled) {
                compiled = !layers.hasNoRenderableLayers();
            }
            AABB box = section.getBoundingBox();
            if (box.intersects(all) && !layers.isEmpty(RenderType.translucent()) && meetsAny(box, reaches)) {
                return true;
            }
        }
        return !compiled;
    }

    /** Whether a box meets any of the others. */
    private static boolean meetsAny(AABB box, AABB[] others) {
        for (AABB other : others) {
            if (box.intersects(other)) {
                return true;
            }
        }
        return false;
    }

    /** The box a light reaches through: its stretch grown by its reach. */
    private static AABB reached(DrawnLight light) {
        return new AABB(light.x1(), light.y1(), light.z1(), light.x2(), light.y2(), light.z2()).inflate(light.reach());
    }
}
