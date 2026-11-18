package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.luminel.lights.RecentCost;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The pass's times as the status shows them, which scripts read, and as the debug screen sums them up: written with a
 * full stop in any language.
 */
class PassTimesTest {
    /** A language that writes a decimal comma. */
    private static final Locale COMMA_LOCALE = Locale.GERMANY;

    private Locale systemLocale;

    @BeforeEach
    void writeWithACommaByDefault() {
        systemLocale = Locale.getDefault();
        Locale.setDefault(COMMA_LOCALE);
    }

    @AfterEach
    void putTheSystemsLanguageBack() {
        Locale.setDefault(systemLocale);
    }

    @Test
    void theReportWritesMillisecondsWithAFullStop() {
        PassTimes times = new PassTimes(PassTimes.PASS);
        times.add(354_000);
        times.add(1_250_000);
        assertEquals("pass 0.802 ms avg, 1.250 ms worst, over 2 frames", times.report());
    }

    @Test
    void theDebugScreenSaysThePassOnTheGpuTheDrawAndLuminelsWorkOnTheProcessorWithAFullStop() {
        PassTimes times = new PassTimes(PassTimes.PASS);
        RecentCost draw = new RecentCost();
        draw.add(250_000);
        draw.add(511_000);
        assertEquals("draw 0.38 ms CPU (worst 0.51), 0.42 ms CPU work", times.summary(draw, 0.4249),
            "nothing timed on the GPU yet, the processor's alone");
        times.add(1_605_000);
        times.add(3_203_000);
        assertEquals("pass 2.40 ms GPU (worst 3.20), draw 0.38 ms CPU (worst 0.51), 0.42 ms CPU work",
            times.summary(draw, 0.4249));
    }

    @Test
    void theDebugScreenSaysThePassGoesUntimedWhereNoGpuTimerIsToBeHad() {
        PassTimes times = new PassTimes(PassTimes.PASS);
        times.untimed();
        assertEquals("pass untimed, draw 0.00 ms CPU (worst 0.00), 1.05 ms CPU work",
            times.summary(new RecentCost(), 1.0451));
    }

    @Test
    void theSecondPassIsNamedInItsReport() {
        PassTimes times = new PassTimes(PassTimes.TRANSLUCENTS);
        times.add(125_000);
        assertEquals("translucents 0.125 ms avg, 0.125 ms worst, over 1 frames", times.report());
    }
}
