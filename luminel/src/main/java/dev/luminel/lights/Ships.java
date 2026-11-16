package dev.luminel.lights;

import dev.luminel.backend.Ship;

/**
 * The ships the registry places lights aboard: moving things that keep their blocks in a plot of their own, far out in
 * the level, and draw them elsewhere, as Sable's do ({@code compat.Sable}). A light given at a block of a ship's plot,
 * in a group without a pose, is drawn where its ship shows that block this frame; in a group following a pose given in
 * the plot's coordinates it is placed by the pose and lies aboard the ship all the same, for the ship's shadows. Faked
 * in the unit tests.
 */
public interface Ships {
    /** No ships: every light is drawn where it is given. */
    Ships NONE = new Ships() {
        @Override
        public boolean inPlotGrid(double x, double z) {
            return false;
        }

        @Override
        public Ship holding(double x, double z) {
            return null;
        }
    };

    /** Whether a place in level blocks, by its x and z, lies in the plot grid, where ships keep their blocks. */
    boolean inPlotGrid(double x, double z);

    /**
     * The ship whose plot holds a place in the plot grid, by its x and z in level blocks, as it is drawn this frame;
     * null when no ship holds it.
     */
    Ship holding(double x, double z);
}
