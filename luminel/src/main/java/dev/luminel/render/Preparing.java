package dev.luminel.render;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luminel.Luminel;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * How far Luminel's shaders have compiled as the game loads, for the loading screen to tell once that has taken a few
 * seconds; a start that finds them in the driver's cache is over before. Used on the render thread.
 */
public final class Preparing {
    /** The keys of these texts in the language file. */
    public static final String TEXTS = "luminel.preparing.";
    /** Stands before the stage on a screen that is not ours. */
    public static final String NAME = "Luminel: ";
    /** Gives a text of these by its key: {@link #text}, or where the game has its language, that. */
    @FunctionalInterface
    public interface Words {
        String say(String key, Object... with);
    }

    /** How many friendly lines there are, one shown after another. */
    static final int LINES = 8;
    private static final long SHOWN_AFTER_NANOS = TimeUnit.SECONDS.toNanos(3);
    private static final long A_LINE_NANOS = TimeUnit.SECONDS.toNanos(8);

    /** The stage of each program that compiles, none while none does, and of those still to compile, both in order. */
    private static List<ShaderStage> all = List.of();
    private static List<ShaderStage> left = new ArrayList<>();
    /** How many of them the driver has done its first half of the work for, or all. */
    private static int halfway;
    /** The stage of the one compiled last; null before the first. */
    private static ShaderStage last;
    private static long since;
    /** A loading screen that has to be told, null for none. */
    private static Runnable screen;

    private Preparing() {
    }

    /** Has a loading screen told, every few ms, while programs compile and once they have. */
    public static void tell(Runnable told) {
        screen = told;
    }

    /** Begins anew, with the stage of each program to compile in their order. */
    public static void begin(List<ShaderStage> programs) {
        since = System.nanoTime();
        halfway = 0;
        last = null;
        all = programs;
        left = new ArrayList<>(programs);
    }

    /** The driver's own threads are done with one more. */
    static void halfway() {
        halfway++;
    }

    /** One more has compiled, whether or not its first half was seen done. */
    public static void compiled(ShaderStage stage) {
        left.remove(stage);
        last = stage;
        halfway = Math.max(halfway, all.size() - left.size());
        if (left.isEmpty()) {
            asked();
        }
    }

    /** Nothing compiles any more, or nobody waits for it. */
    public static void end() {
        left = new ArrayList<>();
        asked();
    }

    /** Tells the screen; one that fails is told no more, so that it can't fail the game's load. */
    static void asked() {
        if (screen == null) {
            return;
        }
        try {
            screen.run();
        } catch (RuntimeException | LinkageError e) {
            screen = null;
            Luminel.LOGGER.warn("The loading screen can't tell how far Luminel's shaders are", e);
        }
    }

    /** Whether it has gone on long enough to be told of. */
    public static boolean shown() {
        return !left.isEmpty() && System.nanoTime() - since > SHOWN_AFTER_NANOS;
    }

    /** The share of the work done, 0 to 1, each program's in two halves. */
    public static float share() {
        return (halfway + all.size() - left.size()) / (2F * all.size());
    }

    /** What compiled last, and how many of its programs have: "Water & glass (3 of 9)"; before the first the driver. */
    public static String stage(Words words) {
        if (left.isEmpty()) {
            return "";
        }
        if (last == null) {
            return words.say("driver");
        }
        int of = Collections.frequency(all, last);
        return stage(words, last, of - Collections.frequency(left, last), of);
    }

    static String stage(Words words, ShaderStage stage, int at, int all) {
        return words.say("stage", words.say(stage.key()), at, all);
    }

    /** The friendly line to show now. */
    public static String line(Words words) {
        return words.say("line" + (1 + (System.nanoTime() - since) / A_LINE_NANOS % LINES));
    }

    /** A text in lines that fit, broken at the space nearest its middle where it does not. */
    public static List<String> lines(String text, boolean fits) {
        int middle = text.length() / 2;
        int after = text.indexOf(' ', middle);
        int before = text.lastIndexOf(' ', middle);
        int at = after < 0 || middle - before < after - middle ? before : after;
        return fits || at < 0 ? List.of(text) : List.of(text.substring(0, at), text.substring(at + 1));
    }

    /** A text of these, from our own language file, as the game has read no language at its first start. */
    public static String text(String key, Object... with) {
        return String.format(Said.TEXTS.get(TEXTS + key).getAsString(), with);
    }

    /** The language file, read once a text is asked for. */
    private static final class Said {
        static final JsonObject TEXTS = read();

        private static JsonObject read() {
            try (InputStream file = Preparing.class.getResourceAsStream("/assets/luminel/lang/en_us.json")) {
                return JsonParser.parseReader(new InputStreamReader(file, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
