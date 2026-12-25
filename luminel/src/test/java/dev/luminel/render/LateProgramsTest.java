package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;

/** Programs compiled in play come one at a time, and anew after a reload. */
class LateProgramsTest {
    private final Driver driver = new Driver();
    private final LatePrograms<String> programs = new LatePrograms<>(driver);

    /** Compiles as the test says, noting what it was given. */
    private static final class Driver implements LatePrograms.Compiler<String> {
        private final List<String> started = new ArrayList<>();
        private boolean aside = true;
        /** Whether a compile takes two steps on the render thread, as where OpenGL's driver compiles aside. */
        private boolean bySteps;
        private CompletableFuture<BooleanSupplier> last;
        /** How many programs were built, or failed, which the game must be done with before the next starts. */
        private int builds;

        @Override
        public boolean aside() {
            return aside;
        }

        @Override
        public CompletableFuture<BooleanSupplier> compile(String program, Executor frames) {
            assertEquals(started.size(), builds, "one more only once every one before is built");
            started.add(program);
            last = aside ? new CompletableFuture<>() : CompletableFuture.completedFuture(this::build);
            return bySteps ? CompletableFuture.supplyAsync(() -> "started", frames)
                .thenApplyAsync(started -> this::build, frames) : last;
        }

        private boolean build() {
            builds++;
            return true;
        }

        private void done(boolean accepted) {
            last.complete(() -> build() && accepted);
        }
    }

    @Test
    void aProgramIsReadyOnceCompiledAndNoFrameWaitsForIt() {
        assertFalse(programs.ready(List.of("a")));
        programs.frame();
        assertFalse(programs.ready(List.of("a")), "still compiling");
        driver.done(true);
        assertFalse(programs.ready(List.of("a")), "put to use only between frames");
        programs.frame();
        assertTrue(programs.ready(List.of("a")));
        programs.frame();
        assertEquals(List.of("a"), driver.started, "compiled once");
    }

    /** The game drops the tasks it was given as a world is left; frames alone finish a compile, whenever they go on. */
    @Test
    void aCompilesStepsAreRunByFramesAndByNothingElse() {
        driver.bySteps = true;
        programs.ready(List.of("a"));
        for (int frame = 0; frame < 2; frame++) {
            assertFalse(programs.ready(List.of("a")));
            programs.frame();
        }
        assertTrue(programs.ready(List.of("a")));
        assertEquals(1, driver.builds);
    }

    @Test
    void aProgramBuiltAheadOfItsFrameIsMissingNoMoreEvenRefused() {
        assertFalse(programs.ready(List.of("a", "b")));
        programs.build("a", "a"::equals);
        programs.build("b", "a"::equals);
        assertEquals(List.of("c"), programs.missing(List.of("a", "b", "c")));
        assertTrue(programs.ready(List.of("a")));
        assertTrue(programs.refused(List.of("b")));
        programs.frame();
        assertEquals(List.of(), driver.started, "a frame has nothing left to compile");
    }

    @Test
    void programsCompileOneAtATimeInTheOrderNeeded() {
        assertFalse(programs.ready(List.of("a", "b", "c")), "every one is compiled, not only the first missing");
        programs.frame();
        programs.frame();
        assertEquals(List.of("a"), driver.started, "one at a time");
        for (int at = 0; at < 3; at++) {
            driver.done(true);
            programs.frame();
        }
        assertEquals(List.of("a", "b", "c"), driver.started);
        assertTrue(programs.ready(List.of("a", "b", "c")));
    }

    @Test
    void whereCompilingHoldsTheRenderThreadAProgramIsBuiltAsAFrameNeedsIt() {
        driver.aside = false;
        assertTrue(programs.ready(List.of("a", "b")), "the frame holds either way, and so misses nothing");
        assertEquals(List.of("a", "b"), driver.started);
    }

    @Test
    void aProgramRefusedIsLeftUntilAReload() {
        programs.ready(List.of("refused", "broken"));
        programs.frame();
        driver.done(false);
        programs.frame();
        driver.builds++;
        driver.last.completeExceptionally(new IllegalStateException("as the test asks"));
        programs.frame();
        for (int frame = 0; frame < 3; frame++) {
            assertFalse(programs.ready(List.of("refused", "broken")));
            programs.frame();
        }
        assertEquals(List.of("refused", "broken"), driver.started);
        assertTrue(programs.refused(List.of("other", "broken")));
        assertFalse(programs.refused(List.of("other")), "one never asked for is not");
        programs.forget(List.of(), program -> true);
        assertFalse(programs.refused(List.of("refused", "broken")));
        programs.ready(List.of("refused"));
        programs.frame();
        assertEquals(List.of("refused", "broken", "refused"), driver.started);
    }

    @Test
    void programsLoadedWithTheGamesAreThereAndOneThatFailsOnlyLeavesItselfOut() {
        programs.forget(List.of("good", "refused", "broken"), LateProgramsTest::builds);
        assertTrue(programs.ready(List.of("good")));
        assertTrue(programs.refused(List.of("refused")) && programs.refused(List.of("broken")));
        assertFalse(programs.ready(List.of("refused", "broken")));
        programs.frame();
        assertEquals(List.of(), driver.started, "neither is tried again in play");
    }

    private static boolean builds(String program) {
        if (program.equals("broken")) {
            throw new UncheckedIOException(new IOException("as the test asks"));
        }
        return program.equals("good");
    }

    @Test
    void aReloadForgetsWhatWasCompiledAndWhatWasCompiling() {
        programs.ready(List.of("a"));
        programs.frame();
        driver.done(true);
        programs.ready(List.of("b"));
        programs.frame();
        programs.forget(List.of(), program -> true);
        assertFalse(programs.ready(List.of("a")), "its build went with the old shaders");
        programs.frame();
        assertEquals(List.of("a", "b"), driver.started, "the driver still has one of the old ones");
        driver.builds++;
        driver.done(true);
        programs.frame();
        assertFalse(programs.ready(List.of("b")), "which is dropped");
        assertEquals(List.of("a", "b", "a"), driver.started, "each is compiled anew once needed");
    }
}
