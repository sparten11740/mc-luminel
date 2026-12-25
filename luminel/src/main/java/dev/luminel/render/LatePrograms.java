package dev.luminel.render;

import dev.luminel.Luminel;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Programs few worlds need, compiled once a frame needs them while the game goes on: one at a time, the next only once
 * the one before is built, so that none holds the same frame as another. Where compiling holds the render thread
 * anyway, a program is built as a frame needs it. One refused is told of once and
 * left until the game loads its shaders again. Used on the render thread; what a program is depends on the version
 * ({@link Compiler}).
 */
final class LatePrograms<P> {
    /** How a version compiles a program, named in the log by its {@code toString}. */
    interface Compiler<P> {
        /**
         * Whether a program compiles off the render thread. By OpenGL's driver it still holds one frame as it is
         * built, on NVIDIA for about a quarter of its compile.
         */
        boolean aside();

        /**
         * Compiles a program as far as that goes off the render thread, any steps needing that thread by {@code
         * frames}, if {@link #aside}. What it gives does the rest there and says whether the program can be drawn with.
         */
        CompletableFuture<BooleanSupplier> compile(P program, Executor frames);
    }

    private final Compiler<P> compiler;
    /** The programs waiting to be compiled. */
    private final Set<P> needed = new LinkedHashSet<>();
    /** Whether each program compiled can be drawn with. */
    private final Map<P, Boolean> compiled = new HashMap<>();
    /** The program compiling, null for one of the old shaders, and what is left of it; null for none. */
    private P compiling;
    private CompletableFuture<BooleanSupplier> rest;
    /** Its steps on the render thread, run by frames: the game drops the tasks given to itself as a world is left. */
    private final Queue<Runnable> steps = new ConcurrentLinkedQueue<>();

    LatePrograms(Compiler<P> compiler) {
        this.compiler = compiler;
    }

    /** Whether programs compile off the render thread now ({@link Compiler#aside}), one after another. */
    boolean aside() {
        return compiler.aside();
    }

    /**
     * Whether every one of the programs a frame needs can be drawn with. The others are compiled in turn, or built at
     * once where that holds the render thread whenever it is done. Asked outside any pass.
     */
    boolean ready(Collection<P> programs) {
        programs.stream().filter(this::isNew).forEach(this::need);
        return programs.stream().allMatch(program -> compiled.getOrDefault(program, false));
    }

    private void need(P program) {
        if (compiler.aside()) {
            needed.add(program);
        } else {
            compiled.put(program, built(program, start(program)));
        }
    }

    /** Whether any of the programs has been refused since the game last loaded its shaders. */
    boolean refused(Collection<P> programs) {
        return programs.stream().anyMatch(program -> Boolean.FALSE.equals(compiled.get(program)));
    }

    /** Those of the programs neither compiled nor refused since the game last loaded its shaders. */
    List<P> missing(Collection<P> programs) {
        return programs.stream().filter(program -> !compiled.containsKey(program)).toList();
    }

    /** Builds a program now, holding the render thread as long as that takes; one that fails is refused as in play. */
    void build(P program, Predicate<P> builds) {
        needed.remove(program);
        compiled.put(program, built(program, CompletableFuture.completedFuture(() -> builds.test(program))));
    }

    private boolean isNew(P program) {
        return !compiled.containsKey(program) && !program.equals(compiling);
    }

    /** Once a frame, outside any pass: puts the program compiling to use if it is done, and starts the next. */
    void frame() {
        for (Runnable step = steps.poll(); step != null; step = steps.poll()) {
            step.run();
        }
        if (rest != null && rest.isDone()) {
            if (compiling != null) {
                compiled.put(compiling, built(compiling, rest));
            }
            rest = null;
            compiling = null;
        }
        if (rest == null) {
            compiling = next();
            rest = compiling == null ? null : start(compiling);
        }
    }

    private P next() {
        if (needed.isEmpty()) {
            return null;
        }
        P program = needed.iterator().next();
        needed.remove(program);
        return program;
    }

    private CompletableFuture<BooleanSupplier> start(P program) {
        Luminel.LOGGER.info("Compiling {}, which a light needs only now", program);
        try {
            return compiler.compile(program, steps::add);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private static <P> boolean built(P program, CompletableFuture<BooleanSupplier> compiled) {
        try {
            if (compiled.join().getAsBoolean()) {
                return true;
            }
            Luminel.LOGGER.error("The driver refused {}; what it draws is left out", program);
        } catch (RuntimeException e) {
            Luminel.LOGGER.error("{} could not be compiled; what it draws is left out", program, e);
        }
        return false;
    }

    /**
     * The game has loaded its shaders again, every program gone with the old: each is compiled anew once needed, after
     * one still compiling, which is then dropped. Those {@code loaded} with the game's are built now, and one that
     * fails is refused as in play, so that it can't fail the game's load.
     */
    void forget(Collection<P> loaded, Predicate<P> builds) {
        compiled.clear();
        loaded.forEach(program -> build(program, builds));
        needed.clear();
        compiling = null;
    }
}
