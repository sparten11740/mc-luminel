package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The loading screens' texts, all in the language file and in letters they have, and what they count. */
class PreparingTest {
    /** The most letters over a bar of NeoForge's loading screen. */
    private static final int OVER_A_BAR = 34;

    @AfterEach
    void end() {
        Preparing.tell(null);
        Preparing.end();
    }

    @Test
    void everyTextIsThereInLettersTheScreensHave() {
        List<String> texts = new ArrayList<>(List.of(Preparing.text("startShort")));
        assertTrue(texts.get(0).length() <= 52, "it ends before the version those screens show beside it");
        texts.add(Preparing.text("start"));
        for (int line = 1; line <= Preparing.LINES; line++) {
            texts.add(Preparing.text("line" + line));
        }
        texts.add(Preparing.text("driver"));
        for (ShaderStage stage : ShaderStage.values()) {
            texts.add(Preparing.stage(Preparing::text, stage, 12, 12));
        }
        texts.stream().skip(2 + Preparing.LINES)
            .forEach(said -> assertTrue((Preparing.NAME + said).length() <= OVER_A_BAR, said));
        texts.addAll(Stream.of("title", "setting", "escape").map(Preparing::text).toList());
        texts.forEach(text -> assertTrue(text.chars().allMatch(letter -> letter >= ' ' && letter <= '~'), text));
    }

    @Test
    void aShaderIsNamedByWhatItLights() {
        assertEquals(ShaderStage.CAVES, ShaderStage.of("depth_lights_partial"));
        assertEquals(ShaderStage.SKY, ShaderStage.of("depth_lights_sky_half"));
        assertEquals(ShaderStage.BLOCKS, ShaderStage.of("depth_lights_stand_in_per_light"));
        assertEquals(ShaderStage.FADES, ShaderStage.of("depth_lights_stand_in_fading"));
        assertEquals(ShaderStage.WATER, ShaderStage.of("depth_lights_translucent_composite"));
        assertEquals(ShaderStage.MASKS, ShaderStage.of("depth_lights_translucent_wrapping_masked"));
        assertEquals(ShaderStage.PARTICLES, ShaderStage.of("hand_light"));
    }

    @Test
    void itCountsWithinAStageAndOverAll() {
        Preparing.begin(List.of(ShaderStage.SKY, ShaderStage.WATER, ShaderStage.FADES, ShaderStage.FADES));
        assertEquals("Graphics driver at work", Preparing.stage(Preparing::text));
        Preparing.halfway();
        Preparing.halfway();
        assertEquals(0.25F, Preparing.share(), "a program is half done once the driver's threads are");
        Preparing.compiled(ShaderStage.WATER);
        Preparing.compiled(ShaderStage.FADES);
        assertEquals("Fading lights (1 of 2)", Preparing.stage(Preparing::text), "the one compiled last, in any order");
        assertEquals(0.5F, Preparing.share());
        assertFalse(Preparing.shown(), "a start as short as this says nothing");
    }

    @Test
    void aLoadingScreenThatFailsIsToldNoMore() {
        AtomicInteger told = new AtomicInteger();
        Preparing.tell(() -> List.of().get(told.getAndIncrement()));
        Preparing.asked();
        Preparing.asked();
        assertEquals(1, told.get());
    }

    @Test
    void aTextTooWideIsBrokenNearItsMiddle() {
        assertEquals(List.of("one two"), Preparing.lines("one two", true));
        assertEquals(List.of("one two", "three four"), Preparing.lines("one two three four", false));
        assertEquals(List.of("wide"), Preparing.lines("wide", false));
    }
}
