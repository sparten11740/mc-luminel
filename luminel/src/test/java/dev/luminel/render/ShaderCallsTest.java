package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Every shader of Luminel's under every set of the defines its pipelines and headers choose among calls only functions
 * of Luminel's it has defined above, so each variant compiles: a pass reading partial volumes alone, wrapping ones too,
 * neither, standing in, standing in while a light fades, the sky path, translucent, the items' target, the particles
 * drawn before the lights, a frame split by distance's near pixels, and the first and second passes at half the
 * resolution, their pixels kept, put together and filled in. It reads {@code #ifdef}, {@code #ifndef} and
 * {@code #else} alone, failing on any other condition, and counts a function defined only by its body, as the shaders
 * declare none ahead of it (Veil's rule on 1.21.1): neither {@code #if} nor a forward declaration is used today.
 */
class ShaderCallsTest {
    /** The shaders under core/ in some tree; each this tree holds is read. */
    private static final List<String> SHADERS = List.of("depth_lights.fsh", "depth_lights.vsh",
        "depth_lights_partial.fsh", "depth_lights_wrapping.fsh", "depth_lights_stand_in.fsh",
        "depth_lights_stand_in_partial.fsh", "depth_lights_stand_in_wrapping.fsh",
        "depth_lights_stand_in_per_light.fsh", "depth_lights_stand_in_per_light_partial.fsh",
        "depth_lights_stand_in_per_light_wrapping.fsh", "depth_lights_stand_in_fading.fsh",
        "depth_lights_stand_in_fading_partial.fsh", "depth_lights_stand_in_fading_wrapping.fsh",
        "depth_lights_stand_in_fading_per_light.fsh", "depth_lights_stand_in_fading_per_light_partial.fsh",
        "depth_lights_stand_in_fading_per_light_wrapping.fsh", "depth_lights_sky.fsh",
        "depth_lights_sky_partial.fsh", "depth_lights_sky_wrapping.fsh", "depth_lights_translucent.fsh",
        "depth_lights_translucent_partial.fsh", "depth_lights_translucent_wrapping.fsh",
        "depth_lights_translucent_half.fsh", "depth_lights_translucent_partial_half.fsh",
        "depth_lights_translucent_wrapping_half.fsh", "depth_lights_translucent_composite.fsh",
        "depth_lights_translucent_partial_composite.fsh", "depth_lights_translucent_wrapping_composite.fsh",
        "hand_light.fsh", "hand_light.vsh", "particle.vsh");
    /** The defines a pipeline or a header may give the shaders, every subset of them tried. */
    private static final List<String> DEFINES = List.of(ShaderContract.PARTIAL_DEFINE, ShaderContract.WRAPPING_DEFINE,
        ShaderContract.STAND_IN_DEFINE, ShaderContract.SKY_YIELD_DEFINE, ShaderContract.STAND_IN_FADING_DEFINE,
        ShaderContract.SURFACE_PER_LIGHT_DEFINE, ShaderContract.TRANSLUCENT_DEFINE, ShaderContract.ITEMS_DEFINE,
        ShaderContract.BEFORE_LIGHTS_DEFINE);
    /**
     * How many of the first defines a first pass may take: its volumes' reads, standing in, the sky path, a fade
     * standing in and a surface worked out for each light.
     */
    private static final int FIRST_PASS_DEFINES = 6;
    /** How many of the first defines the second pass may take beside its own: its volumes' reads. */
    private static final int SECOND_PASS_DEFINES = 2;
    /** The steps of the second pass at half the resolution, each tried with every subset of its defines. */
    private static final List<String> SECOND_HALF_DEFINES = List.of(ShaderContract.HALF_LIGHT_DEFINE,
        ShaderContract.HALF_COMPOSITE_DEFINE);
    /**
     * The steps of a first pass at half the resolution, the composite lean and letting go a light's own block's, each
     * tried with every subset of a first pass's defines.
     */
    private static final List<Set<String>> HALF_DEFINES = List.of(Set.of(ShaderContract.HALF_LIGHT_DEFINE),
        Set.of(ShaderContract.HALF_COMPOSITE_DEFINE),
        Set.of(ShaderContract.HALF_COMPOSITE_DEFINE, ShaderContract.OWN_SKIP_DEFINE),
        Set.of(ShaderContract.HALF_FILL_DEFINE));

    @Test
    void everyFunctionCalledIsDefinedAboveItUnderEveryDefines() throws IOException {
        int read = 0;
        for (String shader : SHADERS) {
            for (Set<String> defines : ShaderDeclarations.exists(shader) ? definesTried() : List.<Set<String>>of()) {
                assertEquals(Set.of(), ShaderDeclarations.of(shader, defines).calledUndefined(),
                    shader + " under " + defines + " calls these before it defines them");
                read++;
            }
        }
        assertTrue(read >= 4 << DEFINES.size(), "the light shader, the hand's and the particles' read: " + read);
    }

    /** The light pass asks NVIDIA's GL compiler not to unroll its loops: in 1.21.1's header, in 1.21.11's shader. */
    @Test
    void theLightPassAsksNvidiaNotToUnroll() throws IOException {
        String holder = ShaderDeclarations.programsInJson()
            ? ShaderDeclarations.resource("/assets/luminel/shaders/include/depth_lights_header.glsl")
            : ShaderDeclarations.coreFile("depth_lights.fsh");
        assertTrue(holder.contains("\n#pragma optionNV(unroll none)\n"), "the light pass holds the pragma");
    }

    /**
     * Every subset of the defines, and each step at half the resolution with every subset of a first pass's and of the
     * second pass's.
     */
    private static List<Set<String>> definesTried() {
        List<Set<String>> tried = new ArrayList<>();
        for (int subset = 0; subset < 1 << DEFINES.size(); subset++) {
            tried.add(definesOf(subset));
        }
        for (int subset = 0; subset < 1 << FIRST_PASS_DEFINES; subset++) {
            for (Set<String> half : HALF_DEFINES) {
                Set<String> defines = definesOf(subset);
                defines.addAll(half);
                tried.add(defines);
            }
        }
        for (int subset = 0; subset < 1 << SECOND_PASS_DEFINES; subset++) {
            for (String half : SECOND_HALF_DEFINES) {
                Set<String> defines = definesOf(subset);
                defines.addAll(Set.of(ShaderContract.TRANSLUCENT_DEFINE, half));
                tried.add(defines);
            }
        }
        return tried;
    }

    /** The defines of a subset, a bit each in {@link #DEFINES}' order, and those every shader lighting points has. */
    private static Set<String> definesOf(int subset) {
        Set<String> defines = new HashSet<>(ShaderDeclarations.litPointDefines());
        for (int at = 0; at < DEFINES.size(); at++) {
            defines.addAll((subset >> at & 1) == 0 ? Set.of() : Set.of(DEFINES.get(at)));
        }
        return defines;
    }
}
