package dev.luminel.backend;

/**
 * The backend picked once a frame, before the level is drawn, and drawn with by that pick: the selector may answer
 * otherwise later in the frame, and a mod's renderer asking the status in between must hear the frame's own.
 */
public final class FramePick {
    private final BackendSelector selector;
    /** The frame's pick from before its level is drawn until it is drawn with; null between frames. */
    private Backend picked;

    public FramePick(BackendSelector selector) {
        this.selector = selector;
    }

    /** Picks the frame's backend, before its level is drawn. */
    public Backend beforeLevel() {
        picked = selector.pick();
        return picked;
    }

    /** The frame's backend as the frame is drawn, picked now only if nothing told of the frame before its level. */
    public Backend drawing() {
        Backend drawing = picked == null ? selector.pick() : picked;
        picked = null;
        return drawing;
    }
}
