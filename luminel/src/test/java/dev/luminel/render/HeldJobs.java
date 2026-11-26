package dev.luminel.render;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Workers for the tests: each job run at once as it is handed over, or, while held, kept until let go, as a worker
 * would leave it unfinished past a frame.
 */
final class HeldJobs implements Executor {
    private final List<Runnable> waiting = new ArrayList<>();
    /** Whether jobs handed over now are kept rather than run. */
    boolean holding;

    @Override
    public void execute(Runnable job) {
        if (holding) {
            waiting.add(job);
        } else {
            job.run();
        }
    }

    /** Runs the jobs kept, in the order handed over, and runs those handed over from now at once. */
    void letGo() {
        holding = false;
        List<Runnable> kept = List.copyOf(waiting);
        waiting.clear();
        kept.forEach(Runnable::run);
    }

    /** Runs the job kept last alone, the others kept still. */
    void runLast() {
        waiting.remove(waiting.size() - 1).run();
    }

    /** How many jobs are kept. */
    int waiting() {
        return waiting.size();
    }

    /** Workers handing their jobs to these, so many in hand at once. */
    Workers workers(int capacity) {
        return new Workers(this, 1, capacity);
    }
}
