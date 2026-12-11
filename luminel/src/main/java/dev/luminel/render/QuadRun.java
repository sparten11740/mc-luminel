package dev.luminel.render;

import net.minecraft.client.renderer.texture.AbstractTexture;

/**
 * Quads following each other back to front that sample the same texture, drawn in one call: from the {@code first},
 * so many {@code quads}, sampling {@code texture}, null for untextured quads.
 */
public record QuadRun(int first, int quads, AbstractTexture texture) {
}
