package dev.luminel.examples;

import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;

/** The placement preview docs/guide.md 7 describes: a block's faces that face the camera, all of them or none. */
final class PlacementPreview {
    /** How far the preview stands off the block's faces, in blocks, so it never fights them for the same depth. */
    private static final double LIFT = 0.002;

    private PlacementPreview() {
    }

    /** Over the block at that place, as overlay quads, so it shows over water and glass. */
    static void draw(LitFrame frame, BlockPos pos, int argb) {
        LitQuads quads = frame.afterTranslucents();
        if (!quads.room(3)) {
            return;
        }
        double x0 = pos.getX() - LIFT;
        double y0 = pos.getY() - LIFT;
        double z0 = pos.getZ() - LIFT;
        double x1 = pos.getX() + 1 + LIFT;
        double y1 = pos.getY() + 1 + LIFT;
        double z1 = pos.getZ() + 1 + LIFT;
        double x = frame.cameraX() < x0 ? x0 : x1;
        double y = frame.cameraY() < y0 ? y0 : y1;
        double z = frame.cameraZ() < z0 ? z0 : z1;
        quads.corner(x, y0, z0, argb);
        quads.corner(x, y1, z0, argb);
        quads.corner(x, y1, z1, argb);
        quads.corner(x, y0, z1, argb);
        quads.corner(x0, y, z0, argb);
        quads.corner(x1, y, z0, argb);
        quads.corner(x1, y, z1, argb);
        quads.corner(x0, y, z1, argb);
        quads.corner(x0, y0, z, argb);
        quads.corner(x1, y0, z, argb);
        quads.corner(x1, y1, z, argb);
        quads.corner(x0, y1, z, argb);
    }
}
