package dev.luminel.render;
//? if >=26.3 {

/*import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/^* The game's pipeline cache frees its shader sources only once no worker of ours reads them. ^/
class LatePipelinesTest {
    /^* Far slower than the first line logged, which alone may take 100 ms here. ^/
    private static final Executor SLOW = CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS);

    @Test
    void theCacheClosesOnlyOnceEveryWorkerHasReadItsSources() {
        CompletableFuture<Void> first = LatePipelines.reads(CompletableFuture.runAsync(() -> { }, SLOW));
        LatePipelines.reads(CompletableFuture.completedFuture(null));
        LatePipelines.closing();
        assertTrue(first.isDone(), "the sources were freed under a worker, a later one done or not");
    }

    @Test
    void aWorkerThatFailedHoldsNoCacheOpenAndFailsNoReload() {
        LatePipelines.reads(CompletableFuture.failedFuture(new IllegalStateException("as the test asks")));
        LatePipelines.closing();
        LatePipelines.reads(CompletableFuture.completedFuture(null));
        LatePipelines.closing();
    }
}
*///?}
