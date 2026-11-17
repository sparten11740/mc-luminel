package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The pass's times as the status shows them, which scripts read: written with a full stop in any language. */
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
    void theSecondPassIsNamedInItsReport() {
        PassTimes times = new PassTimes(PassTimes.TRANSLUCENTS);
        times.add(125_000);
        assertEquals("translucents 0.125 ms avg, 0.125 ms worst, over 1 frames", times.report());
    }
}
