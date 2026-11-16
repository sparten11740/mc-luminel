package dev.luminel.lights;

/**
 * The ships the registry places lights aboard: moving things that keep their blocks in a plot of their own, far out in
 * the level, and draw them elsewhere, as Sable's do ({@code compat.Sable}). Faked in the unit tests.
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

    /** The ship whose plot holds a place, by its x and z in level blocks, as drawn this frame; null for none. */
    Ship holding(double x, double z);
}
