package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Where 1.21.1's plain OpenGL renderer and the pass timers ask the driver anything, read from their sources: a question
 * makes the CPU wait for the driver's thread on NVIDIA's threaded driver, so none is asked in a lit frame but once a
 * moment, as a shader loads or a texture changes, or for a timed frame's queries a few frames on.
 */
class DriverQuestionsTest {
    /** A call that asks the driver for an answer. */
    private static final Pattern QUESTION = Pattern.compile(
        "\\b(getBoundFramebuffer|glCheckFramebufferStatus|_getInteger|glGet\\w*|getValues)\\s*\\(");
    /** A method's first line, four spaces in: its name before the parenthesis. */
    private static final Pattern METHOD = Pattern.compile("^    \\w[\\w<>\\[\\], .]*?\\b(\\w+)\\s*\\([^;]*$");
    /** For each class, the methods that may ask, and when they run. */
    private static final Map<String, Set<String>> MAY_ASK = Map.of(
        // ready: once a moment; complete: as the main color's id changes; depthLike: as the depth copy is remade;
        // bindOverTranslucents: its check only as the overlay's ids change.
        "DepthLightRenderer.java", Set.of("ready", "complete", "depthLike", "bindOverTranslucents"),
        // As a shader loads, and blockIndices once a program.
        "LightShaders.java", Set.of("fits", "blockIndices", "logWhatVeilWarnsOf", "passedOverByVeil"),
        // The shared timer 1.21.1 runs. findClock: once; written and the reads: a query three frames old;
        // timerQueryOpen: a timed frame, only where the driver keeps no timestamps (macOS while read).
        "GlPassTimer.java", Set.of("findClock", "written", "betweenTimestamps", "timerQueryResult", "timerQueryOpen"),
        // The timer from 26.2: timeOf, a pair three frames old.
        "TimestampPassTimer.java", Set.of("timeOf"),
        // run, target: on macOS while read.
        "TimerWakeUp.java", Set.of("run", "target"),
        // As the main depth texture's id changes.
        "VeilLights.java", Set.of("depthFormat"),
        // Once a session, as the GPU's facts are first asked for.
        "DeviceFacts.java", Set.of("read"));

    @Test
    void theDriverIsAskedOnlyWhereItMayBe() throws IOException {
        Path tree = Path.of(System.getProperty("luminel.oldTree"));
        List<String> asked = new ArrayList<>();
        for (Path timer : passTimers()) {
            asked.addAll(questionsOutsidePermitted(timer));
        }
        try (Stream<Path> sources = Files.walk(tree)) {
            for (Path source : sources.filter(path -> path.toString().endsWith(".java")).toList()) {
                asked.addAll(questionsOutsidePermitted(source));
            }
        }
        assertEquals(List.of(), asked, "questions asked of the driver where a lit frame may run them");
    }

    /**
     * Each pass timer, on every tree, times a frame a quarter of a second apart and reads its queries only as
     * {@link PendingQueries} hands them out, so a frame in play never asks after a query it has just written.
     */
    @Test
    void everyPassTimerReadsOnlyQueriesAFewFramesOld() throws IOException {
        List<String> unpaced = new ArrayList<>();
        for (Path timer : passTimers()) {
            String text = Files.readString(timer);
            if (!text.contains("PendingQueries<") || !text.contains(".oldestToAsk()")
                || !text.contains("PassTiming.TIMED_EVERY_NANOS")) {
                unpaced.add(timer.getFileName().toString());
            }
        }
        assertEquals(List.of(), unpaced, "pass timers that time or ask every frame");
    }

    @Test
    void theBoundFramebufferIsAskedOnceAMomentInReady() throws IOException {
        Path renderer = Path.of(System.getProperty("luminel.oldTree"), "dev/luminel/render/DepthLightRenderer.java");
        List<String> lines = Files.readAllLines(renderer);
        List<String> askedIn = new ArrayList<>();
        for (int at = 0; at < lines.size(); at++) {
            if (lines.get(at).contains("getBoundFramebuffer(")) {
                askedIn.add(enclosingMethod(lines, at));
            }
        }
        assertEquals(List.of("ready"), askedIn);
    }

    /** Every tree's pass timers: the classes that implement {@link PassClock}, tests aside. */
    private static List<Path> passTimers() throws IOException {
        Path trees = Path.of(System.getProperty("luminel.sources"));
        try (Stream<Path> sources = Files.walk(trees)) {
            List<Path> timers = new ArrayList<>();
            for (Path source : sources.filter(path -> path.toString().endsWith(".java")
                && !path.startsWith(trees.resolve("test"))).toList()) {
                if (Files.readString(source).contains(" implements PassClock ")) {
                    timers.add(source);
                }
            }
            assertTrue(timers.size() >= 2, "no pass timers found: " + timers);
            return timers;
        }
    }

    /** Each question in a source outside the methods that may ask, as file, line and method. */
    private static List<String> questionsOutsidePermitted(Path source) throws IOException {
        String file = source.getFileName().toString();
        List<String> lines = Files.readAllLines(source);
        List<String> outside = new ArrayList<>();
        for (int at = 0; at < lines.size(); at++) {
            String line = lines.get(at).trim();
            if (line.startsWith("*") || line.startsWith("//") || line.startsWith("/*")) {
                continue;
            }
            Matcher question = QUESTION.matcher(lines.get(at));
            String method = question.find() ? enclosingMethod(lines, at) : null;
            if (method != null && !MAY_ASK.getOrDefault(file, Set.of()).contains(method)) {
                outside.add(file + ":" + (at + 1) + " " + method + " " + question.group(1));
            }
        }
        return outside;
    }

    /** The name of the method a line lies in, read from the nearest method's first line above it. */
    private static String enclosingMethod(List<String> lines, int at) {
        for (int above = at; above >= 0; above--) {
            Matcher method = METHOD.matcher(lines.get(above));
            if (method.find() && !lines.get(above).trim().startsWith("return")) {
                return method.group(1);
            }
        }
        assertTrue(false, "no method above line " + (at + 1));
        return "";
    }
}
