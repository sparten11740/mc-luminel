package dev.luminel.render;

import dev.luminel.Luminel;
import dev.luminel.api.engine.MaskImage;
import dev.luminel.render.DepthGpu.Masked;
import java.util.List;
import java.util.function.Function;

/**
 * The programs drawing lights through their masks, apart from the light shader's others, so a frame without such a
 * light bears none of their cost: compiled with the game's shaders where a mod has made a mask by then
 * ({@link #atStart}), else once a frame needs them ({@link LatePrograms}).
 */
record MaskedPrograms<P>(LatePrograms<P> programs, Function<Masked, List<P>> of) {
    /**
     * Those to compile with the game's shaders, behind its loading screen: all where a mod has made a mask by then, as
     * one keeping it in a constant has, else none.
     */
    static <P> List<P> atStart(Function<Masked, List<P>> of) {
        List<P> masked = atStart(MaskImage.anyMade(), of);
        if (!masked.isEmpty()) {
            Luminel.LOGGER.info("Luminel compiles {} shaders for masks with its others", masked.size());
        }
        return masked;
    }

    /** For the unit test, which can't take a mask made back. */
    static <P> List<P> atStart(boolean maskMade, Function<Masked, List<P>> of) {
        return maskMade ? Masked.FORMS.stream().flatMap(form -> of.apply(form).stream()).distinct().toList()
            : List.of();
    }

    /**
     * The form to draw a frame wanting that one by: until its programs are there the one that can meanwhile
     * ({@link Masked#meanwhile}), compiled first, but where a program is built at once, as both would hold one frame;
     * null while there is neither, its lights then shining as plain beams.
     */
    Masked drawn(Masked wanted) {
        Masked meanwhile = wanted.meanwhile();
        boolean drawnMeanwhile = programs.aside() && ready(meanwhile);
        if (ready(wanted)) {
            return wanted;
        }
        return drawnMeanwhile || ready(meanwhile) ? meanwhile : null;
    }

    private boolean ready(Masked form) {
        return programs.ready(of.apply(form));
    }

    /** Whether a frame wanting that form shows no masks until the game loads its shaders again. */
    boolean refused(Masked wanted) {
        return programs.refused(of.apply(wanted)) && programs.refused(of.apply(wanted.meanwhile()));
    }

    /** Whether a program for some frame is refused until the game loads its shaders again. */
    boolean refused() {
        return Masked.FORMS.stream().anyMatch(form -> programs.refused(of.apply(form)));
    }
}
