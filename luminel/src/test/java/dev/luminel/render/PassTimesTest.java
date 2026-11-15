package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The pass's times as the status shows them, to people and to the play tests' scripts that read them: a millisecond
 * written with a full stop whatever the system's language, as a German or French machine would otherwise write a
 * decimal comma.
 */
class PassTimesTest {
    /** A language that writes a decimal comma, as the machines that showed the fault do. */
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
        PassTimes times = new PassTimes();
        times.add(354_000);
        times.add(1_250_000);
        assertEquals("pass 0.802 ms avg, 1.250 ms worst, over 2 frames", times.report());
    }
}
