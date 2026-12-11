package dev.luminel.examples;

import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SegmentLight;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A run of light pieces fed by one controller, whose pieces pass to another controller as runs split and join. */
final class LuminelRun {
    private final KeyedLightGroup<Long> run = LuminelApi.owner("mymod").<Long>newKeyedGroup().lease(20).shareKeys(true);

    /** One piece of the run: the block it lies on and its color. */
    record Piece(BlockPos pos, int rgb) {
    }

    /** Each client tick: a strip along each piece, kept by its block whatever order the pieces come in. */
    void tick(List<Piece> pieces) {
        Map<Long, Light> lights = new HashMap<>();
        for (Piece piece : pieces) {
            BlockPos pos = piece.pos();
            lights.put(pos.asLong(), SegmentLight.between(pos.getX(), pos.getY() + 0.05, pos.getZ() + 0.5,
                pos.getX() + 1, pos.getY() + 0.05, pos.getZ() + 0.5).color(piece.rgb()).facing(0, 1, 0)
                .standsInFor(10));
        }
        run.set(lights);
    }

    /** How visible the piece on that block was this frame, for a glow of the mod's own at 1 - visibility. */
    float visibility(BlockPos pos) {
        return run.visibility(pos.asLong());
    }
}
