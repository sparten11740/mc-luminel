package dev.luminel.render;

import dev.luminel.backend.BlockCells;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gathers blocks into clusters: two blocks no farther apart than a distance, counted along the axes, are in the same
 * cluster, and so are blocks joined through others. For the blocks lights stand in for ({@link StandIns}), whose light
 * is worked out together where it may meet and apart where it cannot.
 */
final class Clusters {
    private Clusters() {
    }

    /**
     * The clusters of the blocks given, each as {@link BlockCells} packs it and in ascending order: each cluster's
     * blocks in ascending order, the clusters in the order of their least block.
     */
    static List<long[]> of(long[] blocks, int near) {
        int[] leader = new int[blocks.length];
        for (int at = 0; at < blocks.length; at++) {
            leader[at] = at;
        }
        for (int one = 0; one < blocks.length; one++) {
            joinNear(blocks, leader, one, near);
        }
        Map<Integer, List<Long>> gathered = new LinkedHashMap<>();
        for (int at = 0; at < blocks.length; at++) {
            gathered.computeIfAbsent(leaderOf(leader, at), led -> new ArrayList<>()).add(blocks[at]);
        }
        List<long[]> clusters = new ArrayList<>();
        gathered.values().forEach(cluster -> clusters.add(cluster.stream().mapToLong(Long::longValue).toArray()));
        clusters.forEach(Arrays::sort);
        return clusters;
    }

    /** Joins a block's cluster with that of each block after it that lies near it. */
    private static void joinNear(long[] blocks, int[] leader, int one, int near) {
        for (int other = one + 1; other < blocks.length; other++) {
            int apart = Math.abs(BlockCells.x(blocks[one]) - BlockCells.x(blocks[other]))
                + Math.abs(BlockCells.y(blocks[one]) - BlockCells.y(blocks[other]))
                + Math.abs(BlockCells.z(blocks[one]) - BlockCells.z(blocks[other]));
            if (apart <= near) {
                leader[leaderOf(leader, other)] = leaderOf(leader, one);
            }
        }
    }

    /** The block leading a block's cluster, by its place among the blocks. */
    private static int leaderOf(int[] leader, int at) {
        while (leader[at] != at) {
            leader[at] = leader[leader[at]];
            at = leader[at];
        }
        return at;
    }
}
