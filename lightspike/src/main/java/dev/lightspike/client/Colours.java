package dev.lightspike.client;

import java.util.List;
import java.util.Map;

/** The colours the command takes by name, and hex colours as {@code rrggbb}, as test lights are asked for. */
public final class Colours {
    /** The named colours, as 0xRRGGBB. */
    private static final Map<String, Integer> NAMED = Map.ofEntries(
        Map.entry("red", 0xFF2020),
        Map.entry("orange", 0xFF8000),
        Map.entry("yellow", 0xFFE020),
        Map.entry("green", 0x20FF40),
        Map.entry("cyan", 0x20E0FF),
        Map.entry("blue", 0x2040FF),
        Map.entry("purple", 0x9020FF),
        Map.entry("magenta", 0xFF20C0),
        Map.entry("white", 0xFFFFFF),
        Map.entry("warm", 0xFFC880));

    private Colours() {
    }

    /** The names the command suggests. */
    public static List<String> names() {
        return NAMED.keySet().stream().sorted().toList();
    }

    /** The colour of that name or hex, or -1 when it is neither. */
    public static int parse(String word) {
        Integer named = NAMED.get(word.toLowerCase());
        if (named != null) {
            return named;
        }
        if (word.length() != 6) {
            return -1;
        }
        try {
            return Integer.parseInt(word, 16);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static float red(int rgb) {
        return (rgb >> 16 & 0xFF) / 255F;
    }

    public static float green(int rgb) {
        return (rgb >> 8 & 0xFF) / 255F;
    }

    public static float blue(int rgb) {
        return (rgb & 0xFF) / 255F;
    }
}
