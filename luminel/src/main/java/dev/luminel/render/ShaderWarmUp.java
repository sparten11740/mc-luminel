package dev.luminel.render;

import dev.luminel.Luminel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.lwjgl.opengl.ARBParallelShaderCompile;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.KHRParallelShaderCompile;

/**
 * Luminel's shader programs compiled ahead of the game on the driver's own threads, from the very text the game will
 * compile, so the game's own compile finds each in the driver's cache. NVIDIA compiles a program as it links, seconds
 * for each light shader, and the game links them one at a time on its render thread. Only drivers with KHR's or ARB's
 * parallel shader compile are asked: compiling ahead one by one cost the Mac the compile twice.
 */
public final class ShaderWarmUp {
    /** {@code GL_COMPLETION_STATUS_KHR}, the same in ARB's extension. */
    private static final int COMPLETION_STATUS = 0x91B1;
    /** How often the render thread looks whether the driver is done. */
    private static final long POLL_MILLIS = 20;
    /** How often while a world is played, as each look may wait for the driver's threads. */
    private static final long POLL_IN_PLAY_MILLIS = 100;
    /** From how long on a program counts as holding the render thread. */
    private static final long HELD_NANOS = TimeUnit.MILLISECONDS.toNanos(20);
    /** How long the render thread looks before it waits for the driver instead, as no deadline binds the driver. */
    private static final long PATIENCE_NANOS = TimeUnit.SECONDS.toNanos(30);
    /** The driver's compiler threads asked for, as many as it likes, which is also what it reads until anyone asks. */
    private static final int ALL_THREADS = -1;
    /** The most errors other code left that a poll takes first, bounded as a lost context gives them without end. */
    private static final int MOST_LEFT_ERRORS = 8;

    /** Whether the driver's completion status is still asked, rather than its link status waited for. */
    private boolean polling = true;
    private final List<Integer> programs = new ArrayList<>();
    private final List<Integer> shaders = new ArrayList<>();
    private final long started = System.nanoTime();
    private long took = -1;
    /** How many programs, in order, the driver is known to have compiled. */
    private int linked;

    /**
     * A program as the game will compile it: its shaders' text and its vertex attributes by location, null where the
     * game binds none.
     */
    public record Program(String vertex, String fragment, List<String> attributes) {
    }

    /**
     * Checks the device on the render thread before reading or expanding any sources for the optional warm-up.
     * Only the source work runs in the background. The game's own load follows even when warming up fails.
     */
    static CompletableFuture<ShaderWarmUp> prepare(BooleanSupplier openGl, Supplier<List<Program>> programs,
        boolean fragmentFirst, Executor background, Executor renderThread) {
        return CompletableFuture.supplyAsync(() -> openGl.getAsBoolean() && supported(), renderThread)
            .thenCompose(enabled -> enabled ? CompletableFuture.supplyAsync(programs, background)
                .thenApplyAsync(sources -> start(sources, fragmentFirst), renderThread)
                : CompletableFuture.completedFuture(null))
            .exceptionally(ShaderWarmUp::skipped);
    }

    /**
     * Has the driver compile one program ahead while a world is played, its steps on the render thread run by {@code
     * frames}; completes there once it has, or could not. Worth its code for the largest: the game's own compile of a
     * stand-in program freezes one frame for up to 5 s on an RTX 5090, this holds one for 0.5 to 1.2 s.
     */
    static CompletableFuture<ShaderWarmUp> ahead(Supplier<Program> program, boolean fragmentFirst, Executor background,
        Executor frames) {
        return prepare(() -> true, () -> List.of(program.get()), fragmentFirst, background, frames)
            .thenCompose(warmUp -> warmUp == null ? CompletableFuture.completedFuture(null)
                : warmUp.whenDone(warmUp::doneInPlay, POLL_IN_PLAY_MILLIS, frames))
            .exceptionally(ShaderWarmUp::skipped);
    }

    /** Whether the driver has threads of its own to compile on, asked on the render thread. */
    static boolean onDriversThreads() {
        GLCapabilities gl = GL.getCapabilities();
        return gl.GL_KHR_parallel_shader_compile || gl.GL_ARB_parallel_shader_compile;
    }

    private static boolean supported() {
        if (onDriversThreads()) {
            return true;
        }
        Luminel.LOGGER.info("Luminel's shaders are not compiled ahead: the driver has no parallel shader compile");
        return false;
    }

    /** Starts each shader once on the render thread, attaching the fragment first where the game does so. */
    private static ShaderWarmUp start(List<Program> programs, boolean fragmentFirst) {
        GLCapabilities gl = GL.getCapabilities();
        askForThreads(gl);
        ShaderWarmUp warmUp = new ShaderWarmUp();
        Map<String, Integer> made = new HashMap<>();
        for (Program program : programs) {
            int id = GL20.glCreateProgram();
            List<String> attributes = program.attributes();
            for (int at = 0; at < attributes.size(); at++) {
                bind(id, at, attributes.get(at));
            }
            int vertex = warmUp.shader(made, GL20.GL_VERTEX_SHADER, program.vertex());
            int fragment = warmUp.shader(made, GL20.GL_FRAGMENT_SHADER, program.fragment());
            GL20.glAttachShader(id, fragmentFirst ? fragment : vertex);
            GL20.glAttachShader(id, fragmentFirst ? vertex : fragment);
            GL20.glLinkProgram(id);
            warmUp.programs.add(id);
        }
        return warmUp;
    }

    /**
     * Asks the driver for its compiler threads only while no one has, as NVIDIA compiles each program as it is linked
     * until asked, and a count another mod or the player set stays.
     */
    private static void askForThreads(GLCapabilities gl) {
        if (GL11.glGetInteger(KHRParallelShaderCompile.GL_MAX_SHADER_COMPILER_THREADS_KHR) != ALL_THREADS) {
            return;
        }
        if (gl.GL_KHR_parallel_shader_compile) {
            KHRParallelShaderCompile.glMaxShaderCompilerThreadsKHR(ALL_THREADS);
        } else {
            ARBParallelShaderCompile.glMaxShaderCompilerThreadsARB(ALL_THREADS);
        }
    }

    private static void bind(int program, int location, String attribute) {
        if (attribute != null) {
            GL20.glBindAttribLocation(program, location, attribute);
        }
    }

    private int shader(Map<String, Integer> made, int type, String text) {
        return made.computeIfAbsent(type + ":" + text, key -> newShader(type, text));
    }

    private int newShader(int type, String text) {
        int id = GL20.glCreateShader(type);
        GL20.glShaderSource(id, text);
        GL20.glCompileShader(id);
        shaders.add(id);
        return id;
    }

    /**
     * Completes once the driver has compiled every program of a warm-up, looked at every few ms by the game's own
     * executor, which the loading bar does not count; with null for none or one that failed.
     */
    public static CompletableFuture<ShaderWarmUp> whenDone(ShaderWarmUp warmUp, Executor game) {
        return warmUp == null ? CompletableFuture.completedFuture(null)
            : warmUp.whenDone(warmUp::done, POLL_MILLIS, game).exceptionally(ShaderWarmUp::skipped);
    }

    private CompletableFuture<ShaderWarmUp> whenDone(BooleanSupplier asked, long pollMillis, Executor game) {
        CompletableFuture<ShaderWarmUp> done = new CompletableFuture<>();
        Executor later = CompletableFuture.delayedExecutor(pollMillis, TimeUnit.MILLISECONDS, game);
        new Runnable() {
            @Override
            public void run() {
                try {
                    if (asked.getAsBoolean()) {
                        done.complete(ShaderWarmUp.this);
                    } else {
                        later.execute(this);
                    }
                } catch (RuntimeException e) {
                    done.completeExceptionally(e);
                }
            }
        }.run();
        return done;
    }

    /**
     * Whether the driver has compiled every program, asked on the render thread; once it has, they are deleted, the
     * driver keeping them in its cache. False after each program that held the thread, so that the game draws a frame.
     */
    private boolean done() {
        if (polling) {
            clearLeftErrors();
        }
        while (linked < programs.size()) {
            long asked = System.nanoTime();
            if (!linked(programs.get(linked))) {
                return false;
            }
            linked++;
            if (System.nanoTime() - asked > HELD_NANOS) {
                return false;
            }
        }
        if (took < 0) {
            delete();
            took = System.nanoTime() - started;
        }
        return true;
    }

    /** {@link #done}, asking no more than that: a look for errors may wait for the driver too. */
    private boolean doneInPlay() {
        for (int program : programs) {
            if (GL20.glGetProgrami(program, COMPLETION_STATUS) == GL11.GL_FALSE
                && System.nanoTime() - started < PATIENCE_NANOS) {
                return false;
            }
        }
        delete();
        return true;
    }

    private void delete() {
        programs.forEach(GL20::glDeleteProgram);
        shaders.forEach(GL20::glDeleteShader);
    }

    /**
     * Whether the driver has linked a program. NVIDIA's calls one complete with half its work done, and does the rest,
     * by which alone it comes into its cache, as its link status is asked, holding the thread. That is asked at once
     * where asking the completion status fails or has taken too long.
     */
    private boolean linked(int program) {
        if (polling) {
            boolean complete = GL20.glGetProgrami(program, COMPLETION_STATUS) != GL11.GL_FALSE;
            polling = GL11.glGetError() == GL11.GL_NO_ERROR && System.nanoTime() - started < PATIENCE_NANOS;
            if (polling && !complete) {
                return false;
            }
        }
        GL20.glGetProgrami(program, GL20.GL_LINK_STATUS);
        return true;
    }

    /** Takes the errors the game or other mods left since the last poll, so an error asked after is the poll's own. */
    private static void clearLeftErrors() {
        int taken = 0;
        while (taken < MOST_LEFT_ERRORS && GL11.glGetError() != GL11.GL_NO_ERROR) {
            taken++;
        }
    }

    /** Logs how long the programs took ahead, and the game's own compile after, given where it is timed. */
    public void logLoaded(long gameCompileNanos) {
        Luminel.LOGGER.info("Luminel compiled its {} shaders ahead in {} s on the driver's threads{}", programs.size(),
            seconds(took),
            gameCompileNanos < 0 ? "" : ", the game's compile of them then took " + seconds(gameCompileNanos) + " s");
    }

    /** Logs why the programs were not compiled ahead, the game compiling them all the same; null for no warm-up. */
    public static ShaderWarmUp skipped(Throwable why) {
        Luminel.LOGGER.warn("Luminel's shaders were not compiled ahead", why);
        return null;
    }

    private static String seconds(long nanos) {
        return String.format(Locale.ROOT, "%.1f", nanos / 1e9);
    }
}
