package dev.luminel.examples;

import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SegmentLight;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A controller can pass pieces to another controller when a run splits or joins. */
final class LuminelRun {
    private final KeyedLightGroup<Long> run = LuminelApi.owner("mymod").<Long>newKeyedGroup().lease(20).shareKeys(true);

    /** A piece identified by its block, with its current color. */
    record Piece(BlockPos pos, int rgb) {
    }

    /** Updates each piece by block position so the order can change between ticks. */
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

    /** Returns the piece's visibility. Draw its glow at 1 - visibility. */
    float visibility(BlockPos pos) {
        return run.visibility(pos.asLong());
    }
}
