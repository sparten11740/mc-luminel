package dev.luminel.api;

/**
 * What a frame's batches of quads share: the most quads it draws, counted over all of them, the thread they are
 * added on and the call of a mod's they are added in.
 */
final class QuadBudget {
    /** The most quads a frame draws, every mod's and every batch's together: 768 KB of corners. */
    static final int MAX_QUADS = 8192;

    /** The thread the frame was made on, the client's main thread in the game. */
    private final Thread thread = Thread.currentThread();
    /** The quads begun and not dropped, whole or not; never more than the most a frame draws. */
    private int begun;
    private int whole;
    /** Whether Luminel has handed the frame to a mod's call, and whether one is running now. */
    private boolean called;
    private boolean inCall;

    /** Throws unless a corner may be added now: on the frame's thread, within the call it was handed in. */
    void check() {
        if (Thread.currentThread() != thread) {
            throw new IllegalStateException("Quads are added on the thread their frame was made on, the client's main"
                + " thread, not " + Thread.currentThread().getName());
        }
        if (called && !inCall) {
            throw new IllegalStateException("Quads are added within the call the frame was handed in, which has"
                + " returned");
        }
    }

    /** Takes room for a quad's first corner; false once the frame holds the most it draws. */
    boolean begin() {
        if (begun == MAX_QUADS) {
            return false;
        }
        begun++;
        return true;
    }

    /** A quad begun has its fourth corner. */
    void finish() {
        whole++;
    }

    /** A quad begun was left short, and gives its room back. */
    void abandon() {
        begun--;
    }

    /** Whether that many more quads may be begun. */
    boolean room(int quads) {
        return MAX_QUADS - begun >= quads;
    }

    /** That many whole quads were dropped, and give their room back. */
    void drop(int quads) {
        begun -= quads;
        whole -= quads;
    }

    void beginCall() {
        called = true;
        inCall = true;
    }

    void endCall() {
        inCall = false;
    }

    /** The whole quads of every batch. */
    int quads() {
        return whole;
    }
}
