package dev.luminel.examples;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SegmentLight;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A run of light pieces fed by one controller, whose pieces pass to another controller as runs split and join. */
final class LuminelRun {
    private final LightGroup run = LuminelApi.owner("mymod").group().lease(20).shareKeys(true);

    /** One piece of the run: the block it lies on and its colour. */
    record Piece(BlockPos pos, int rgb) {
    }

    /** Each client tick: a strip along each piece, kept by its block whatever order the pieces come in. */
    void tick(List<Piece> pieces) {
        Map<Long, Light> lights = new HashMap<>();
        for (Piece piece : pieces) {
            BlockPos pos = piece.pos();
            lights.put(pos.asLong(), SegmentLight.between(pos.getX(), pos.getY() + 0.05, pos.getZ() + 0.5,
                pos.getX() + 1, pos.getY() + 0.05, pos.getZ() + 0.5).colour(piece.rgb()).facing(0, 1, 0)
                .standingInFor(10));
        }
        run.set(lights);
    }

    /** How strongly the piece on that block was drawn this frame, for a glow of the mod's own at 1 - shown. */
    float shown(BlockPos pos) {
        return run.shownFor(pos.asLong());
    }
}
