package dev.luminel.render;

import java.util.concurrent.Executor;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The threads that work out the lights' visibility volumes and the shadow mask's planes off the render thread, from
 * copies of Luminel's own grids the render thread takes and hands them: they touch nothing of the game's nor the
 * GPU's, and the render thread takes their results back. A worker for every {@link #CORES_A_WORKER} cores, at least one
 * and at most {@link #MOST_THREADS}, so a small machine keeps its cores for the game; the jobs waiting are run in
 * order of their rank, and their number is bounded by those handing them over ({@link #capacity}).
 */
final class Workers {
    /** How many of the machine's cores make a worker. */
    static final int CORES_A_WORKER = 4;
    /** The most workers, however many cores the machine has. */
    static final int MOST_THREADS = 3;
    /** How many jobs a worker may have in hand, waiting or under way, so a job's copy is fresh when it starts. */
    static final int JOBS_A_WORKER = 16;

    /** The workers shared by every renderer on the client, made the first time one asks. */
    private static Workers shared;

    private final Executor executor;
    private final int threads;
    private final int capacity;

    /** Jobs run by {@code executor}, that many threads of them, at most {@code capacity} in hand at once. */
    Workers(Executor executor, int threads, int capacity) {
        this.executor = executor;
        this.threads = threads;
        this.capacity = capacity;
    }

    /** A job run in order of its rank, the least first, then in the order handed over. */
    interface Job extends Runnable, Comparable<Job> {
    }

    /** The client's workers, made with their threads the first time this is asked. */
    static synchronized Workers shared() {
        if (shared == null) {
            int threads = threadsFor(Runtime.getRuntime().availableProcessors());
            shared = new Workers(pool(threads), threads, threads * JOBS_A_WORKER);
        }
        return shared;
    }

    /**
     * Jobs run at once on the thread handing them over, as the play tests hold them to compare pictures and the unit
     * tests to keep each frame's work in the frame; {@code capacity} are handed over a frame.
     */
    static Workers inline(int capacity) {
        return new Workers(Runnable::run, 0, capacity);
    }

    /** How many workers a machine of that many cores gets. */
    static int threadsFor(int cores) {
        return Math.clamp(cores / CORES_A_WORKER, 1, MOST_THREADS);
    }

    /** A pool of daemon threads below the game's priority, its queue ordered by the jobs' rank. */
    private static Executor pool(int threads) {
        AtomicInteger made = new AtomicInteger();
        ThreadFactory named = job -> worker(job, made.incrementAndGet());
        return new ThreadPoolExecutor(threads, threads, 0, TimeUnit.SECONDS, new PriorityBlockingQueue<>(), named);
    }

    /** A worker's thread, numbered: a daemon, so the game quits whatever it holds, a step below normal priority. */
    private static Thread worker(Runnable job, int number) {
        Thread thread = new Thread(job, "Luminel worker " + number);
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    }

    /** Hands a job over to be run, on a worker or, for inline workers, at once. */
    void hand(Job job) {
        executor.execute(job);
    }

    /** How many jobs may be in hand at once, those handed over and not yet taken back. */
    int capacity() {
        return capacity;
    }

    /** How many threads work, 0 for jobs run at once on the thread handing them over. */
    int threads() {
        return threads;
    }
}
