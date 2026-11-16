package dev.luminel.examples;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A stand-in for Minecraft's client, with the members the examples read, named as the game names them: the level the
 * player is in, the player, and {@code execute}, which hands a task to the client's main thread. The game's level and
 * player are a {@code ClientLevel} and a {@code LocalPlayer}, which the examples read as the level and entity they are.
 * The game runs a task handed from another thread at its loop's next turn; here the tasks wait until a test runs them.
 */
class Minecraft {
    private static final Minecraft INSTANCE = new Minecraft();

    public Level level;
    public Entity player;
    /** The tasks handed over and not run yet. */
    private final Queue<Runnable> tasks = new ConcurrentLinkedQueue<>();

    public static Minecraft getInstance() {
        return INSTANCE;
    }

    public void execute(Runnable task) {
        tasks.add(task);
    }

    /** Runs the tasks handed over, on the calling thread, as the game's main thread does at its loop's next turn. */
    void runTasks() {
        Runnable task = tasks.poll();
        while (task != null) {
            task.run();
            task = tasks.poll();
        }
    }
}
