package dev.luminel.render;

import dev.luminel.backend.BlockCells;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * The game's light without the blocks lights stand in for ({@link dev.luminel.api.Light#standingIn}), as the client
 * keeps it for the level the player is in while our renderer draws: a second grid of the game's light round the camera
 * ({@link GameLightGrid}), the first's but for the blocks that come out dimmer without those blocks' own light
 * ({@link LightWithout}), from which the shader finds those blocks' share of what each pixel shows.
 *
 * <p>Of the blocks the placed lights lie in, as the registry gives them, those that give off light and lie in the grid
 * are stood in for, the nearest {@link #MOST_BLOCKS} to the camera. They are gathered into clusters, those near enough
 * for their light to meet, and the light without each cluster is worked out apart, in steps of at most
 * {@link #WORK_NANOS} a frame, the last finished light shown meanwhile: that is safe, as the shader only takes out and
 * recolours what the two grids differ by, where stand-in lights fall. A cluster is worked out when its blocks change,
 * and again when the game's light changes within its reach or a chunk arrives there, but then at most once every
 * {@link #REST_NANOS}, so that a redstone clock beside a lamp cannot have it worked out every tick. Nothing here runs
 * each frame but the look for work to do; a light changing colour changes nothing.
 */
public final class StandIns {
    /**
     * The most blocks stood in for at once, the nearest the camera first: 256, as many as the lights a frame draws,
     * which holds a strip round a room of nine blocks by nine (36) or a run of 80 several times over.
     */
    public static final int MOST_BLOCKS = 256;
    /** The time a frame may spend working the light without a cluster out, in nanoseconds: a millisecond. */
    static final long WORK_NANOS = 1_000_000L;
    /**
     * The least time between a cluster's light being worked out and worked out again as the game's light changes
     * round it, in nanoseconds: half a second, ten ticks.
     */
    static final long REST_NANOS = 500_000_000L;
    /** How far apart two blocks may lie, counted along the axes, for their light to meet: twice a lamp's reach. */
    private static final int MEETING = 2 * LightWithout.REACH;
    /** How many frames the report averages the cost over. */
    private static final int TIMED_FRAMES = 240;
    private static final double NANOS_PER_MILLI = 1_000_000.0;

    /** The level as the stand-ins read it. */
    public interface Level extends LightWithout.Blocks, GameLightGrid.Sections {
        /** Whether the block's chunk is loaded. */
        boolean loaded(int x, int z);
    }

    /** Blocks stood in for whose light may meet, with the light without them once worked out. */
    private static final class Cluster {
        final long[] blocks;
        /** The least and the most section its blocks' light reaches, on each axis. */
        final int[] leastSection = new int[3];
        final int[] mostSection = new int[3];
        /** The blocks dimmer without the cluster, with their light then; null until first worked out. */
        Long2ByteMap lowered;
        /** The clusters it took the place of, whose light is shown until its own is worked out. */
        List<Cluster> before = List.of();
        /** Whether the light is to be worked out again, and when it last was, by the frames' clock. */
        boolean stale = true;
        long finishedAt;

        Cluster(long[] blocks) {
            this.blocks = blocks;
            Arrays.fill(leastSection, Integer.MAX_VALUE);
            Arrays.fill(mostSection, Integer.MIN_VALUE);
            for (long block : blocks) {
                int[] at = {BlockCells.x(block), BlockCells.y(block), BlockCells.z(block)};
                for (int axis = 0; axis < 3; axis++) {
                    leastSection[axis] = Math.min(leastSection[axis], at[axis] - LightWithout.REACH >> 4);
                    mostSection[axis] = Math.max(mostSection[axis], at[axis] + LightWithout.REACH >> 4);
                }
            }
        }

        boolean reaches(int sectionX, int sectionY, int sectionZ) {
            return reachesColumn(sectionX, sectionZ) && sectionY >= leastSection[1] && sectionY <= mostSection[1];
        }

        boolean reachesColumn(int sectionX, int sectionZ) {
            return sectionX >= leastSection[0] && sectionX <= mostSection[0] && sectionZ >= leastSection[2]
                && sectionZ <= mostSection[2];
        }

        /** The light to show for the cluster: its own once worked out, until then that of those it replaced. */
        void addShown(Long2ByteMap into) {
            if (lowered != null) {
                into.putAll(lowered);
            } else {
                before.forEach(cluster -> into.putAll(cluster.lowered));
            }
        }
    }

    /** The second grid, which holds the first's light but for the blocks dimmer without the blocks stood in for. */
    private final GameLightGrid grid = new GameLightGrid();
    /** Whether the grid has been read whole once, before which it is not handed to a frame. */
    private boolean read;
    /** The registry's count of changes its blocks were last taken at, and the camera's section then. */
    private int version = -1;
    private final int[] cameraSection = new int[3];
    /** The sections holding a block a light lies in, a change of light in which has the blocks looked at again. */
    private final LongOpenHashSet candidateSections = new LongOpenHashSet();
    private boolean lookAgain;
    private long lookedAt;
    /** The blocks stood in for, in ascending order, and as a set. */
    private long[] blocks = BlockCells.NONE;
    private final LongOpenHashSet blockSet = new LongOpenHashSet();
    private List<Cluster> clusters = List.of();
    /** The blocks dimmer without the blocks stood in for, as shown now, and the sections holding any. */
    private Long2ByteOpenHashMap lowered = new Long2ByteOpenHashMap();
    private LongOpenHashSet loweredSections = new LongOpenHashSet();
    /** The cluster being worked out, with its light so far, or null. */
    private Cluster working;
    private LightWithout light;
    private long workedNanos;
    private int workedFrames;
    /** What the last cluster worked out cost, for the report, and how many have been. */
    private long lastNanos;
    private int lastFrames;
    private int lastReached;
    private int workedOut;
    private final long[] frameNanos = new long[TIMED_FRAMES];
    private long frames;

    /**
     * A frame: looks at the blocks the placed lights lie in ({@code candidates}, each as {@link BlockCells} packs it)
     * if {@code candidatesVersion} says they changed, the camera has passed into another section or the game's light
     * changed where one lies, and works on the light without them for at most {@link #WORK_NANOS}; then moves and
     * reads the second grid. {@code now} and {@code clock} are in nanoseconds.
     */
    public void frame(Collection<Long> candidates, int candidatesVersion, Level level, double cameraX, double cameraY,
        double cameraZ, long now, LongSupplier clock) {
        long started = clock.getAsLong();
        grid.follow(cameraX, cameraY, cameraZ);
        int[] section = {sectionOf(cameraX), sectionOf(cameraY), sectionOf(cameraZ)};
        boolean due = lookAgain && now - lookedAt >= REST_NANOS;
        if (candidatesVersion != version || due || !Arrays.equals(section, cameraSection)) {
            version = candidatesVersion;
            System.arraycopy(section, 0, cameraSection, 0, section.length);
            lookAgain = false;
            lookedAt = now;
            look(candidates, level, cameraX, cameraY, cameraZ);
        }
        work(level, now, clock);
        grid.update((sectionX, sectionY, sectionZ, into) -> readWithout(level, sectionX, sectionY, sectionZ, into),
            LevelGameLight.READ_BUDGET_NANOS, clock);
        read |= grid.sectionsRead() == SectionWindow.SLOTS;
        frameNanos[(int) (frames++ % TIMED_FRAMES)] = clock.getAsLong() - started;
    }

    /** The second grid for a frame to draw with, or null while no block is stood in for or it is not yet read. */
    public GameLightGrid grid() {
        return read && blocks.length > 0 ? grid : null;
    }

    /** How many of those blocks, each as {@link BlockCells} packs it, are stood in for now. */
    public int standsInFor(long[] among) {
        int count = 0;
        for (long block : among) {
            count += blockSet.contains(block) ? 1 : 0;
        }
        return count;
    }

    /** Notes the game's light changing in a section: the clusters whose light reaches it are worked out again. */
    public void lightChanged(int sectionX, int sectionY, int sectionZ) {
        grid.sectionChanged(sectionX, sectionY, sectionZ);
        lookAgain |= candidateSections.contains(sectionKey(sectionX, sectionY, sectionZ));
        for (Cluster cluster : clusters) {
            cluster.stale |= cluster.reaches(sectionX, sectionY, sectionZ);
        }
    }

    /** Notes a chunk arriving: the clusters whose light reaches its column are worked out again. */
    public void chunkArrived(int chunkX, int chunkZ) {
        grid.chunkArrived(chunkX, chunkZ);
        for (long section : candidateSections) {
            lookAgain |= BlockCells.x(section) == chunkX && BlockCells.z(section) == chunkZ;
        }
        for (Cluster cluster : clusters) {
            cluster.stale |= cluster.reachesColumn(chunkX, chunkZ);
        }
    }

    /** Notes a chunk leaving. */
    public void chunkLeft(int chunkX, int chunkZ) {
        grid.chunkLeft(chunkX, chunkZ);
    }

    /**
     * What standing in costs and holds, for the renderer's report: the blocks stood in for and their clusters, the
     * blocks dimmer without them, what the last cluster worked out took, and the time a frame spent on all of it.
     */
    public String report() {
        long sum = 0;
        long worst = 0;
        int timed = (int) Math.min(frames, TIMED_FRAMES);
        for (int at = 0; at < timed; at++) {
            sum += frameNanos[at];
            worst = Math.max(worst, frameNanos[at]);
        }
        return String.format(Locale.ROOT, "stand-ins for %d blocks in %d clusters, %d blocks dimmer, worked out %d"
            + " times, last %.3f ms over %d frames for %d blocks reached; %.3f ms avg, %.3f ms worst a frame",
            blocks.length, clusters.size(), lowered.size(), workedOut, lastNanos / NANOS_PER_MILLI, lastFrames,
            lastReached, timed == 0 ? 0 : sum / (double) timed / NANOS_PER_MILLI, worst / NANOS_PER_MILLI);
    }

    /** How often the light without a cluster has been worked out, for the checks that it is not without cause. */
    public int workedOut() {
        return workedOut;
    }

    /**
     * Looks at the blocks the lights lie in: those in the grid, loaded and giving off light are stood in for, the
     * nearest the camera first up to {@link #MOST_BLOCKS}; if they are not the blocks stood in for already, they are
     * gathered into clusters anew.
     */
    private void look(Collection<Long> candidates, Level level, double cameraX, double cameraY, double cameraZ) {
        candidateSections.clear();
        LongArrayList giving = new LongArrayList();
        for (long block : candidates) {
            int x = BlockCells.x(block);
            int y = BlockCells.y(block);
            int z = BlockCells.z(block);
            candidateSections.add(sectionKey(x >> 4, y >> 4, z >> 4));
            if (grid.holds(x >> 4, y >> 4, z >> 4) && level.loaded(x, z) && LightWithout.gives(level.traits(x, y, z))) {
                giving.add(block);
            }
        }
        giving.sort((one, other) -> Double.compare(distanceSquared(one, cameraX, cameraY, cameraZ),
            distanceSquared(other, cameraX, cameraY, cameraZ)));
        long[] nearest = giving.subList(0, Math.min(giving.size(), MOST_BLOCKS)).toLongArray();
        Arrays.sort(nearest);
        if (!Arrays.equals(nearest, blocks)) {
            blocks = nearest;
            blockSet.clear();
            blockSet.addAll(LongArrayList.wrap(nearest));
            gather();
        }
    }

    /**
     * Gathers the blocks stood in for into clusters. A cluster of the same blocks as before is kept, with its light;
     * a new one shows, until its own light is worked out, the light of those before it that held any of its blocks.
     */
    private void gather() {
        List<Cluster> before = clusters;
        List<Cluster> gathered = new ArrayList<>();
        for (long[] together : Clusters.of(blocks, MEETING)) {
            Cluster kept = null;
            for (Cluster cluster : before) {
                kept = Arrays.equals(cluster.blocks, together) ? cluster : kept;
            }
            gathered.add(kept != null ? kept : replacing(new Cluster(together), before));
        }
        clusters = gathered;
        if (working != null && !gathered.contains(working)) {
            working = null;
            light = null;
        }
        show();
    }

    /** A new cluster showing, until worked out, the light shown for the clusters before that held any of its blocks. */
    private static Cluster replacing(Cluster cluster, List<Cluster> before) {
        LongOpenHashSet held = new LongOpenHashSet(cluster.blocks);
        List<Cluster> replaced = new ArrayList<>();
        for (Cluster old : before) {
            if (Arrays.stream(old.blocks).anyMatch(held::contains)) {
                replaced.addAll(old.lowered != null ? List.of(old) : old.before);
            }
        }
        cluster.before = replaced;
        return cluster;
    }

    /**
     * Works on the light without a cluster: the one in hand, or the next to be worked out, a new one at once and one
     * whose light changed once it has rested {@link #REST_NANOS}; done, its light is shown.
     */
    private void work(Level level, long now, LongSupplier clock) {
        if (working == null) {
            working = next(now);
            if (working == null) {
                return;
            }
            working.stale = false;
            light = new LightWithout(level, working.blocks);
            workedNanos = 0;
            workedFrames = 0;
        }
        long started = clock.getAsLong();
        boolean done = light.work(clock, started + WORK_NANOS);
        workedNanos += clock.getAsLong() - started;
        workedFrames++;
        if (done) {
            working.lowered = light.lowered();
            working.before = List.of();
            working.finishedAt = now;
            lastNanos = workedNanos;
            lastFrames = workedFrames;
            lastReached = light.reached();
            workedOut++;
            working = null;
            light = null;
            show();
        }
    }

    /** The next cluster to work out, or null when none is due. */
    private Cluster next(long now) {
        for (Cluster cluster : clusters) {
            if (cluster.stale && (cluster.lowered == null || now - cluster.finishedAt >= REST_NANOS)) {
                return cluster;
            }
        }
        return null;
    }

    /** Shows the clusters' light as it stands, and has the sections it differs in, or did, read again. */
    private void show() {
        Long2ByteOpenHashMap shown = new Long2ByteOpenHashMap();
        clusters.forEach(cluster -> cluster.addShown(shown));
        LongOpenHashSet sections = new LongOpenHashSet();
        for (long block : shown.keySet()) {
            sections.add(sectionKey(BlockCells.x(block) >> 4, BlockCells.y(block) >> 4, BlockCells.z(block) >> 4));
        }
        LongOpenHashSet changed = new LongOpenHashSet(loweredSections);
        changed.addAll(sections);
        for (long section : changed) {
            grid.sectionChanged(BlockCells.x(section), BlockCells.y(section), BlockCells.z(section));
        }
        lowered = shown;
        loweredSections = sections;
    }

    /** Reads a section as the first grid's, its blocks dimmer without the blocks stood in for at their light then. */
    private void readWithout(Level level, int sectionX, int sectionY, int sectionZ, byte[] into) {
        level.read(sectionX, sectionY, sectionZ, into);
        if (!loweredSections.contains(sectionKey(sectionX, sectionY, sectionZ))) {
            return;
        }
        for (int block = 0; block < GameLightGrid.SECTION_BYTES; block++) {
            long at = BlockCells.of((sectionX << 4) + (block & 15), (sectionY << 4) + (block >> 8),
                (sectionZ << 4) + (block >> 4 & 15));
            if (lowered.containsKey(at)) {
                into[block] = GameLightGrid.packed(lowered.get(at), into[block] & 15);
            }
        }
    }

    private static int sectionOf(double coordinate) {
        return (int) Math.floor(coordinate) >> 4;
    }

    private static long sectionKey(int sectionX, int sectionY, int sectionZ) {
        return BlockCells.of(sectionX, sectionY, sectionZ);
    }

    private static double distanceSquared(long block, double x, double y, double z) {
        double dx = BlockCells.x(block) + 0.5 - x;
        double dy = BlockCells.y(block) + 0.5 - y;
        double dz = BlockCells.z(block) + 0.5 - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
