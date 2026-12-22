package dev.luminel.render;

import java.util.Locale;
import java.util.Optional;

/**
 * How many of a frame's pixels our renderer works the lights out at: every one, or one in every 2, 3 or 4 pixels of
 * every 2nd, 3rd or 4th row, giving each other pixel the light of those round it on its own surface, or shading it
 * whole where none is. {@link #AUTO}, the default, picks by the window's size ({@link #spacing}).
 */
public enum LightDetail {
    AUTO(0), FULL(1), HALF(2), THIRD(3), QUARTER(4);

    /**
     * The rows of pixels {@link #AUTO} aims to keep, or the columns in a window higher than wide: 1080p's at a spacing
     * of 2. The view's angle is set by the height, so a wide window's columns lie as close as its rows.
     */
    static final int KEPT_LINES = 540;

    private final int held;

    LightDetail(int held) {
        this.held = held;
    }

    /**
     * How many pixels apart, across and up, the pixels shaded lie in a target of that size; 1 for every one.
     * {@link #AUTO} takes the spacing, 2 to 4, whose lines kept across the shorter side come nearest
     * {@link #KEPT_LINES}, the finer of two as near.
     */
    public int spacing(int width, int height) {
        if (this != AUTO) {
            return held;
        }
        int side = Math.min(width, height);
        int nearest = HALF.held;
        for (int spacing = THIRD.held; spacing <= QUARTER.held; spacing++) {
            if (missesKeptLines(side, spacing) < missesKeptLines(side, nearest)) {
                nearest = spacing;
            }
        }
        return nearest;
    }

    private static int missesKeptLines(int side, int spacing) {
        return Math.abs(kept(side, spacing) - KEPT_LINES);
    }

    /** How many pixels are kept along a side that long, a last one short of the spacing too. */
    static int kept(int side, int spacing) {
        return (side + spacing - 1) / spacing;
    }

    /** Its name as the settings file and the commands spell it. */
    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The detail of that name in any case, if there is one. */
    public static Optional<LightDetail> named(String name) {
        String given = name.trim();
        for (LightDetail detail : values()) {
            if (detail.name().equalsIgnoreCase(given)) {
                return Optional.of(detail);
            }
        }
        return Optional.empty();
    }

    /**
     * What the setting it replaced, {@code halfResolution}, and its command call it: "auto", "off" for every pixel, and
     * "on" for any held apart.
     */
    public String halfWord() {
        return switch (this) {
            case AUTO -> "auto";
            case FULL -> "off";
            default -> "on";
        };
    }

    /** The detail a word of that setting stands for, in any case; "on" is every 2nd pixel, as it drew. */
    public static Optional<LightDetail> ofHalfWord(String word) {
        String given = word.trim();
        for (LightDetail detail : new LightDetail[] {AUTO, FULL, HALF}) {
            if (detail.halfWord().equalsIgnoreCase(given)) {
                return Optional.of(detail);
            }
        }
        return Optional.empty();
    }

    /** What the status says of pixels shaded that far apart. */
    public static String describe(int spacing) {
        return switch (spacing) {
            case 1 -> "every pixel";
            case 2 -> "every 2nd pixel of every 2nd row";
            case 3 -> "every 3rd pixel of every 3rd row";
            default -> "every " + spacing + "th pixel of every " + spacing + "th row";
        };
    }
}
