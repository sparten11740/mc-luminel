package dev.luminel.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The names the command takes read the same whatever the system's language: under Turkish, which lowers I to a
 * dotless i, a colour named in capitals is still found.
 */
class NamesTest {
    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");

    @Test
    void aColourNamedInCapitalsIsFoundUnderTurkish() {
        Locale was = Locale.getDefault();
        try {
            Locale.setDefault(TURKISH);
            assertEquals(0xFFFFFF, Colours.parse("WHITE"));
        } finally {
            Locale.setDefault(was);
        }
    }
}
