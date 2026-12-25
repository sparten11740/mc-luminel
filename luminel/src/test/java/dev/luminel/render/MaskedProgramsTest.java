package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.SpotMask;
import dev.luminel.api.engine.MaskImage;
import dev.luminel.render.DepthGpu.Masked;
import dev.luminel.render.DepthGpu.Shading;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;

/** The forms of the light shader drawing lights through their masks. */
class MaskedProgramsTest {
    private static final Masked PER_LIGHT = new Masked(Shading.STAND_IN_PER_LIGHT, true);
    private static final Masked FADING = new Masked(Shading.STAND_IN_FADING, true);

    @Test
    void aFadeIsDrawnAsWithoutOneUntilItsOwnProgramsAreThere() {
        List<String> asked = new ArrayList<>();
        LatePrograms<String> late = new LatePrograms<>(compiler(true, asked, PER_LIGHT.toString()));
        MaskedPrograms<String> programs = new MaskedPrograms<>(late, form -> List.of(form.toString()));
        assertEquals(null, programs.drawn(FADING));
        late.frame();
        assertEquals(List.of(PER_LIGHT.toString()), asked, "compiled first, as it draws every such frame");
        late.frame();
        assertEquals(PER_LIGHT, programs.drawn(FADING));
        late.frame();
        assertEquals(PER_LIGHT, programs.drawn(FADING), "its own is refused");
        assertFalse(programs.refused(FADING), "drawn all the same");
        assertTrue(programs.refused(), "but mods are told");
        assertEquals(new Masked(null, false), new Masked(null, false).meanwhile());
    }

    @Test
    void builtAtOnceAFadesOwnProgramsComeAloneUnlessRefused() {
        List<String> asked = new ArrayList<>();
        assertEquals(FADING, atOnce(asked, FADING.toString()).drawn(FADING));
        assertEquals(List.of(FADING.toString()), asked, "no other holds the same frame");
        assertEquals(PER_LIGHT, atOnce(asked, PER_LIGHT.toString()).drawn(FADING));
    }

    private static MaskedPrograms<String> atOnce(List<String> asked, String there) {
        return new MaskedPrograms<>(new LatePrograms<>(compiler(false, asked, there)),
            form -> List.of(form.toString()));
    }

    /** Compiles off the render thread or not, refusing every program but the one there. */
    private static LatePrograms.Compiler<String> compiler(boolean aside, List<String> asked, String there) {
        return new LatePrograms.Compiler<>() {
            @Override
            public boolean aside() {
                return aside;
            }

            @Override
            public CompletableFuture<BooleanSupplier> compile(String program, Executor frames) {
                asked.add(program);
                return CompletableFuture.completedFuture(() -> there.equals(program));
            }
        };
    }

    @Test
    void everyFrameHasAForm() {
        for (Shading shading : Shading.values()) {
            assertTrue(Masked.FORMS.containsAll(List.of(new Masked(shading, false), new Masked(shading, true))),
                shading.toString());
        }
        assertEquals(10, Masked.FORMS.size(), "four shaders of the first pass and the second pass, whole and at some"
            + " pixels");
    }

    @Test
    void theProgramsCompileWithTheGamesOnlyOnceAModHasMadeAMask() {
        assertEquals(List.of(), MaskedPrograms.atStart(false, MaskedProgramsTest::of),
            "nobody's start grows longer for masks no mod uses");
        assertEquals(List.of("shared", "own"), MaskedPrograms.atStart(true, MaskedProgramsTest::of), "each once");
        SpotMask.of("luminel_test:textures/mask/any.png");
        assertTrue(MaskImage.anyMade());
    }

    @Test
    void oneProgramRefusedIsMasksNotDrawnUntilTheShadersLoadAgain() {
        LatePrograms<String> late = new LatePrograms<>(compiler(false, new ArrayList<>(), ""));
        MaskedPrograms<String> programs = new MaskedPrograms<>(late, MaskedProgramsTest::of);
        assertFalse(programs.refused(), "none was needed yet");
        late.forget(List.of("shared", "own"), "shared"::equals);
        assertTrue(programs.refused());
        Masked plain = new Masked(Shading.PLAIN, false);
        assertEquals(plain, programs.drawn(plain), "a frame needing none of it is drawn still");
        late.forget(List.of("shared", "own"), program -> true);
        assertFalse(programs.refused());
    }

    private static List<String> of(Masked form) {
        return form.half() ? List.of("shared", "own") : List.of("shared");
    }
}
