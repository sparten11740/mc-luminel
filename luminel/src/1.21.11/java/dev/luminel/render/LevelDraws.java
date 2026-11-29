package dev.luminel.render;

import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.gizmos.SimpleGizmoCollector;

/**
 * What the game's level renderer keeps of the frame it draws that {@link TranslucentDraws} reads, which each loader's
 * mixin on it gives it; a renderer the mixin did not reach has none of it.
 */
public interface LevelDraws {
    /** The sections the game draws this frame. */
    List<SectionRenderDispatcher.RenderSection> luminel$visibleSections();

    /** The gizmos the game has gathered from its debug renderers and block entities, until a frame's take them. */
    SimpleGizmoCollector luminel$gizmos();

    /**
     * The blocks a piston has just moved, as {@code BlockPos.asLong}, each drawn as a moving block until its section is
     * built again: none before 26.3.
     */
    LongSet luminel$movedBlocks();
}
