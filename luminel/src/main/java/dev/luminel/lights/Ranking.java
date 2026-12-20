package dev.luminel.lights;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * The frame's ranking of the lights that may be drawn: those in sight first, then higher priority, then the larger
 * contribution, then the one placed first along x, y and z, then the one gathered first; and the best few of many,
 * found by keeping the best so far in a heap rather than ranking them all, or all of them sorted where all fit.
 */
final class Ranking {
    private static final Comparator<PlacedLight> BEST_FIRST = Ranking::compare;
    /** The best lights so far, the worst of them on top, to be pushed out by a better one. */
    private final PriorityQueue<PlacedLight> kept = new PriorityQueue<>((a, b) -> compare(b, a));
    private final List<PlacedLight> best = new ArrayList<>();

    /** The best {@code most} of the lights given, best first; the same list each call, filled afresh. */
    List<PlacedLight> best(List<PlacedLight> lights, int most) {
        kept.clear();
        best.clear();
        if (most <= 0) {
            return best;
        }
        if (lights.size() <= most) {
            best.addAll(lights);
            best.sort(BEST_FIRST);
            return best;
        }
        for (int at = 0; at < lights.size(); at++) {
            PlacedLight light = lights.get(at);
            if (kept.size() < most) {
                kept.add(light);
            } else if (compare(light, kept.peek()) < 0) {
                kept.poll();
                kept.add(light);
            }
        }
        while (!kept.isEmpty()) {
            best.add(kept.poll());
        }
        Collections.reverse(best);
        return best;
    }

    /** The best the last call found, best first, kept until the next call or {@link #forget}. */
    List<PlacedLight> lastBest() {
        return best;
    }

    /** Forgets the best found, as the level they lit is left. */
    void forget() {
        best.clear();
    }

    /** Below 0 when {@code a} ranks above {@code b}, above 0 when below; 0 only for the same light. */
    static int compare(PlacedLight a, PlacedLight b) {
        return compare(a, b, a.contribution, b.contribution);
    }

    /** Whether {@code a} ranks above {@code b} by what each adds to the picture, neither favored. */
    static boolean outranks(PlacedLight a, PlacedLight b) {
        return compare(a, b, a.merit, b.merit) < 0;
    }

    private static int compare(PlacedLight a, PlacedLight b, double aAdds, double bAdds) {
        if (a.inSight != b.inSight) {
            return a.inSight ? -1 : 1;
        }
        if (a.group.priority != b.group.priority) {
            return b.group.priority.compareTo(a.group.priority);
        }
        int byContribution = Double.compare(rankable(bAdds), rankable(aAdds));
        return byContribution != 0 ? byContribution : byPlace(a, b);
    }

    /** Between lights adding alike, the one placed first along x, y then z, whatever order they came in. */
    private static int byPlace(PlacedLight a, PlacedLight b) {
        int byX = Double.compare(a.x1(), b.x1());
        if (byX != 0) {
            return byX;
        }
        int byY = Double.compare(a.y1(), b.y1());
        if (byY != 0) {
            return byY;
        }
        int byZ = Double.compare(a.z1(), b.z1());
        return byZ != 0 ? byZ : Integer.compare(a.gathered, b.gathered);
    }

    /** A contribution to rank by: one that is not a finite number, from a light placed nowhere, ranks last. */
    private static double rankable(double contribution) {
        return Double.isFinite(contribution) ? contribution : Double.NEGATIVE_INFINITY;
    }
}
