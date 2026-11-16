package dev.luminel.lightfiles;

import dev.luminel.api.Light;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;

/**
 * The light a pack gives one block state: a point or a segment, as it lies in a block at the level's origin. Each state
 * has one at most, which every block of the state shares.
 */
public final class StateLight {
    private final Light atOrigin;

    StateLight(Light atOrigin) {
        this.atOrigin = atOrigin;
    }

    /** Whether blocks of the state side by side may be lit as one: a point may, drawn out into a segment. */
    public boolean joins() {
        return atOrigin instanceof PointLight;
    }

    /**
     * The light of so many blocks of the state side by side along x from that place: the one block's, or for a state
     * that {@link #joins} a segment from the first block's point to the last's.
     */
    public Light along(int x, int y, int z, int blocks) {
        if (blocks == 1 || !(atOrigin instanceof PointLight point)) {
            return in(x, y, z);
        }
        Light run = SegmentLight.between(x + point.x(), y + point.y(), z + point.z(), x + blocks - 1 + point.x(),
            y + point.y(), z + point.z()).colour(point.colour()).intensity(point.intensity()).reach(point.reach())
            .standingIn(point.standsIn());
        return point.hasFacing() ? run.facing(point.facingX(), point.facingY(), point.facingZ()) : run;
    }

    /** The light of the block at that place in the level. */
    public Light in(int x, int y, int z) {
        if (atOrigin instanceof SegmentLight segment) {
            return segment.movedTo(x + segment.x1(), y + segment.y1(), z + segment.z1(), x + segment.x2(),
                y + segment.y2(), z + segment.z2());
        }
        PointLight point = (PointLight) atOrigin;
        return point.movedTo(x + point.x(), y + point.y(), z + point.z());
    }
}
