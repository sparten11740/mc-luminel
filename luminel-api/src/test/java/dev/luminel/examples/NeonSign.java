package dev.luminel.examples;

import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SegmentLight;
import java.util.HashMap;
import java.util.Map;

/** The lights of a neon sign. All tubes breathe together, except a failing one that buzzes. */
final class NeonSign {
    private final KeyedLightGroup<Piece> tubes = LuminelApi.owner("mymod").<Piece>newKeyedGroup().lease(20);

    /** One light of the sign: the tube it belongs to and its position along that tube. */
    record Piece(int tube, int piece) {
    }

    /** Called every client tick of the sign's block entity. Tubes breathe over 4 s, the failing one isn't eased. */
    void tick(BlockEntity sign, Map<Piece, SegmentLight> pieces, int failing) {
        long time = sign.getLevel().getGameTime() + 1; // the time the next frames show
        float breath = breath(time + 1); // smooth lights get there a tick late
        long seed = sign.getBlockPos().asLong();
        float buzz = dropsOut(seed, failing, time) ? 0.15F
            : breath(time) * (0.92F + 0.08F * noise(seed, failing, time));
        Map<Piece, Light> lights = new HashMap<>();
        pieces.forEach((piece, light) -> lights.put(piece,
            piece.tube() == failing ? light.intensity(buzz).smooth(false) : light.intensity(breath)));
        tubes.set(lights);
    }

    /** How bright the tubes are at a game time: they breathe between 0.5 and 1 over 4 s. */
    static float breath(long time) {
        return 0.75F + 0.25F * (float) Math.sin(Math.floorMod(time, 80) * Math.PI / 40);
    }

    /** Whether the tube is out. Decided in steps of 4 ticks, so it drops out at most three times a second. */
    static boolean dropsOut(long sign, int tube, long time) {
        return noise(sign, tube, -1 - time / 4) < 0.2F;
    }

    /** A number from 0 to 1, the same on every client for a sign, tube and step. Drop-outs use negative steps. */
    static float noise(long sign, int tube, long step) {
        long hash = sign * 0x9E3779B97F4A7C15L + tube * 0xC2B2AE3D27D4EB4FL + step;
        hash = (hash ^ hash >>> 30) * 0xBF58476D1CE4E5B9L;
        hash = (hash ^ hash >>> 27) * 0x94D049BB133111EBL;
        return ((hash ^ hash >>> 31) >>> 40) / (float) (1 << 24);
    }
}
