package dev.luminel.render;

import dev.luminel.Luminel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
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
    private static final long HELD_NANOS = TimeUnit.MILLISECONDS.toNanos(5);
    /** How long the game is waited for to draw a frame, as one that draws none has to load too. */
    private static final long A_FRAME_NANOS = TimeUnit.SECONDS.toNanos(1);
    /**
     * How long the render thread looks without another program done before it waits for the driver instead, as no
     * deadline binds the driver. NVIDIA's own threads work on them for about 30 s with an RTX 5090 laptop.
     */
    private static final long PATIENCE_NANOS = TimeUnit.MINUTES.toNanos(1);
    /** How soon the driver has the longest program of each stage from its cache; it compiles none of them as fast. */
    private static final long CACHED_NANOS = TimeUnit.MILLISECONDS.toNanos(100);
    private static final long LOOK_NANOS = TimeUnit.MILLISECONDS.toNanos(1);
    /** The driver's compiler threads asked for, as many as it likes, which is also what it reads until anyone asks. */
    private static final int ALL_THREADS = -1;
    /** The most errors other code left that a poll takes first, bounded as a lost context gives them without end. */
    private static final int MOST_LEFT_ERRORS = 8;

    /**
     * The render thread, by the game's own executor, which the loading bar does not count. The game drops the tasks it
     * has as a world is left, and a loading screen waiting for one of them would then stay for good, so each is handed
     * over again until it has run.
     */
    static final Executor GAME = ShaderWarmUp::untilRun;

    /** Whether the driver's completion status is still asked, rather than its link status waited for. */
    private boolean polling = true;
    private final List<Integer> programs = new ArrayList<>();
    private final List<Integer> shaders = new ArrayList<>();
    private final long started = System.nanoTime();
    /** The programs whose link status is still to be asked, and those of them the driver calls complete. */
    private final List<Linking> waiting = new ArrayList<>();
    private final List<Linking> complete = new ArrayList<>();
    /** The game's time for a frame as a program held the thread, which another frame changes; none is negative. */
    private long heldAfter = -1;
    /** The stage of the program finished last. */
    private ShaderStage finishing;
    /** When the last program was found further. */
    private long progressed = started;

    /** A program the driver has been given, and whether it is the longest of its stage, finished last of that. */
    private record Linking(int id, ShaderStage stage, boolean longest) {
    }

    /**
     * A program as the game will compile it: its shaders' text and its vertex attributes by location, null where the
     * game binds none; and what the loading screen calls it.
     */
    public record Program(String vertex, String fragment, List<String> attributes, ShaderStage stage) {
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

    /**
     * Has the driver start every program on the render thread; none, giving null, where it has the longest of each
     * stage from its cache at once. Each is finished after the rest of its stage, so the cache holds that too, but for
     * a shorter one an update changed alone.
     */
    private static ShaderWarmUp start(List<Program> programs, boolean fragmentFirst) {
        if (programs.isEmpty()) {
            return null;
        }
        askForThreads(GL.getCapabilities());
        ShaderWarmUp warmUp = new ShaderWarmUp();
        Map<String, Integer> made = new HashMap<>();
        Map<ShaderStage, Program> longest = new EnumMap<>(ShaderStage.class);
        programs.forEach(program -> longest.merge(program.stage(), program, ShaderWarmUp::longer));
        longest.values().forEach(program -> warmUp.start(program, true, fragmentFirst, made));
        List<Program> others = programs.stream().filter(program -> !longest.containsValue(program)).toList();
        if (!others.isEmpty() && warmUp.cached()) {
            warmUp.delete();
            Luminel.LOGGER.info("The driver has Luminel's {} shaders in its cache", programs.size());
            return null;
        }
        others.forEach(program -> warmUp.start(program, false, fragmentFirst, made));
        warmUp.waiting.sort(Comparator.comparing(Linking::stage));
        return warmUp;
    }

    private static Program longer(Program one, Program other) {
        return other.fragment().length() > one.fragment().length() ? other : one;
    }

    /** Starts a program, each shader once, attaching the fragment first where the game does so. */
    private void start(Program program, boolean longest, boolean fragmentFirst, Map<String, Integer> made) {
        int id = GL20.glCreateProgram();
        List<String> attributes = program.attributes();
        for (int at = 0; at < attributes.size(); at++) {
            bind(id, at, attributes.get(at));
        }
        int vertex = shader(made, GL20.GL_VERTEX_SHADER, program.vertex());
        int fragment = shader(made, GL20.GL_FRAGMENT_SHADER, program.fragment());
        GL20.glAttachShader(id, fragmentFirst ? fragment : vertex);
        GL20.glAttachShader(id, fragmentFirst ? vertex : fragment);
        GL20.glLinkProgram(id);
        programs.add(id);
        waiting.add(new Linking(id, program.stage(), longest));
    }

    /** Whether the driver has all those started at once, and none of them refused. */
    private boolean cached() {
        long from = System.nanoTime();
        while (!waiting.stream().allMatch(ShaderWarmUp::isComplete)) {
            if (System.nanoTime() - from > CACHED_NANOS) {
                return false;
            }
            LockSupport.parkNanos(LOOK_NANOS);
        }
        return waiting.stream()
            .allMatch(program -> GL20.glGetProgrami(program.id, GL20.GL_LINK_STATUS) != GL11.GL_FALSE)
            && System.nanoTime() - from < CACHED_NANOS;
    }

    private static boolean isComplete(Linking program) {
        return GL20.glGetProgrami(program.id, COMPLETION_STATUS) != GL11.GL_FALSE;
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
     * Completes once the driver has compiled every program of a warm-up, looked at every few ms on the render thread;
     * with null for none or one that failed.
     */
    static CompletableFuture<ShaderWarmUp> whenDone(ShaderWarmUp warmUp) {
        return CompletableFuture.runAsync(() -> Preparing.begin(warmUp == null ? List.of()
            : warmUp.waiting.stream().map(Linking::stage).toList()), GAME)
            .thenCompose(begun -> warmUp == null ? CompletableFuture.completedFuture(null)
                : warmUp.whenDone(warmUp::done, POLL_MILLIS, GAME)).exceptionally(ShaderWarmUp::broken);
    }

    private static ShaderWarmUp broken(Throwable why) {
        GAME.execute(Preparing::end);
        return skipped(why);
    }

    /** Hands the game a task until it has run, which it runs once. */
    private static void untilRun(Runnable task) {
        AtomicBoolean ran = new AtomicBoolean();
        handOver(() -> {
            if (ran.compareAndSet(false, true)) {
                task.run();
            }
        }, ran);
    }

    private static void handOver(Runnable task, AtomicBoolean ran) {
        Minecraft.getInstance().execute(task);
        if (!ran.get()) {
            CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS).execute(() -> handOver(task, ran));
        }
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
     * driver keeping them in its cache. After each program that held the thread the game first goes once round its
     * loop, drawing a frame and answering its window, which Windows else calls frozen after 5 s.
     */
    private boolean done() {
        Preparing.asked();
        if (heldAfter == Minecraft.getInstance().getFrameTimeNs()
            && System.nanoTime() - progressed < A_FRAME_NANOS) {
            return false;
        }
        if (polling) {
            clearLeftErrors();
            lookForComplete();
        }
        while (!waiting.isEmpty()) {
            Linking next = next();
            if (next == null) {
                return false;
            }
            long asked = System.nanoTime();
            link(next);
            if (progressed - asked > HELD_NANOS) {
                heldAfter = Minecraft.getInstance().getFrameTimeNs();
                return false;
            }
        }
        delete();
        Luminel.LOGGER.info("Luminel compiled its {} shaders ahead in {} s on the driver's threads", programs.size(),
            String.format(Locale.ROOT, "%.1f", (System.nanoTime() - started) / 1e9));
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
     * Looks which programs the driver calls complete, in whatever order it gets to them. No more is asked once that
     * fails or none has come for too long.
     */
    private void lookForComplete() {
        for (Linking program : waiting) {
            if (!complete.contains(program) && isComplete(program)) {
                complete.add(program);
                Preparing.halfway();
                progressed = System.nanoTime();
            }
        }
        polling = GL11.glGetError() == GL11.GL_NO_ERROR && System.nanoTime() - progressed < PATIENCE_NANOS;
    }

    /**
     * The next program to finish, null while the driver is done with none: one of the same stage as the last if there
     * is any, as the loading screen names that, and a stage's longest after the rest of it.
     */
    private Linking next() {
        return (polling ? complete : waiting).stream().filter(program -> !program.longest || waiting.stream()
            .noneMatch(other -> !other.longest && other.stage == program.stage))
            .min(Comparator.comparing(program -> program.stage != finishing)).orElse(null);
    }

    /**
     * Has the driver finish a program: NVIDIA's calls one complete with half its work done, and does the rest, by which
     * alone it comes into its cache, as its link status is asked, holding the thread.
     */
    private void link(Linking program) {
        GL20.glGetProgrami(program.id, GL20.GL_LINK_STATUS);
        finishing = program.stage;
        waiting.remove(program);
        complete.remove(program);
        Preparing.compiled(program.stage);
        progressed = System.nanoTime();
    }

    /** Takes the errors the game or other mods left since the last poll, so an error asked after is the poll's own. */
    private static void clearLeftErrors() {
        int taken = 0;
        while (taken < MOST_LEFT_ERRORS && GL11.glGetError() != GL11.GL_NO_ERROR) {
            taken++;
        }
    }

    /** Logs why the programs were not compiled ahead, the game compiling them all the same; null for no warm-up. */
    public static ShaderWarmUp skipped(Throwable why) {
        Luminel.LOGGER.warn("Luminel's shaders were not compiled ahead", why);
        return null;
    }
}
