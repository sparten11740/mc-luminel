package dev.luminel.render;

/**
 * Times the light pass on the GPU, as a version's GPU API lets it be timed: with a timer query round the pass or a
 * timestamp either side of it. Frame rate alone hides what one pass costs.
 */
public interface PassClock {
    /** Starts timing the pass about to be drawn, when this frame is one to time. */
    void begin();

    /** Ends the pass's timing, if it was timed, and collects what earlier frames have finished. */
    void end();

    /** Forgets the times taken so far, while the pass is not drawn, so the report never shows a pass that stopped. */
    void forget();

    /**
     * The pass's average and worst time over the last frames timed; that it goes untimed, once the clock has given up;
     * or null when nothing is timed yet.
     */
    String report();

    /** The pass's times the report is made of. */
    PassTimes times();
}
