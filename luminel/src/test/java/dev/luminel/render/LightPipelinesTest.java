package dev.luminel.render;
//? if >=1.21.11 {

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
//? if <26.4
import net.minecraft.client.renderer.RenderPipelines;
//? if >=26.1 {
/*import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
*///?}
//? if >=26.2 {
/*import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.GpuFormat;
import org.joml.Vector4fc;
*///?}

/**
 * The pipelines of the light shader, the first pass, the second and each variant, and of the hand's lightmap, against
 * what their shaders' stages declare under each pipeline's defines: the uniform blocks, and the samplers this version
 * asks a pipeline to name ({@link ShaderDeclarations#samplersNamed}); each of Luminel's passes binding just the
 * samplers its pipeline names; and the first pass at half the resolution writing what its targets hold, the half
 * target cleared to none kept.
 */
class LightPipelinesTest {
    /** The light shader's pipelines, each a variant of it, as {@link LightPipelines} names them. */
    private static final String VARIANTS = "pipeline/depth_lights";
    private static final String SHADER = "depth_lights";
    /** The hand's lightmap's fragment shader; its vertex shader, the game's screen quad, declares nothing. */
    private static final String HAND_SHADER = "hand_light.fsh";
    /** Mods' quads' shaders, the vertex and the fragment shader under that name. */
    private static final String QUADS_SHADER = "lit_quads";
    /** The uniform blocks the game's includes Luminel's shaders import declare. */
    private static final Map<String, Set<String>> GAME_BLOCKS = Map.of("fog.glsl", Set.of(LightPipelines.FOG_UNIFORM),
        "projection.glsl", Set.of(LightPipelines.PROJECTION_UNIFORM), "dynamictransforms.glsl",
        Set.of("DynamicTransforms"));
    /** The stand-in shaders working a pixel's surface out for each light, the ones a frame split by distance takes. */
    private static final List<DepthGpu.Shading> SPLIT_SHADINGS = List.of(DepthGpu.Shading.STAND_IN_PER_LIGHT,
        DepthGpu.Shading.STAND_IN_FADING_PER_LIGHT);

    @Test
    void eitherQuadPassesExactlyThePixelsMarkedForFilling() throws IOException {
        String includes = "/assets/luminel/shaders/include/";
        String lighting = ShaderDeclarations.resource(includes + "lighting.glsl");
        String depth = ShaderDeclarations.resource(includes + "depth_lights.glsl");
        assertTrue(lighting.contains("const float LUMINEL_QUAD_NEAR_DEPTH = 0.25;"));
        assertTrue(lighting.contains("const float LUMINEL_QUAD_DEPTH = 0.5;"));
        assertTrue(depth.contains("const float LUMINEL_HALF_FILL_MARK = 0.0;"));
        assertTrue(depth.contains("const float LUMINEL_HALF_NO_MARK = 1.0;"));
        assertEquals(1.0, DepthLightRenderer.NOTHING_MARKED);
    }

    /** Every pipeline drawing without masks: those the game loads, and the items' where Fabulous graphics have them. */
    static List<RenderPipeline> plain() {
        List<RenderPipeline> plain = new ArrayList<>(LightPipelines.all());
        //? if <26.1 {
        assertTrue(LightPipelines.items().stream().noneMatch(plain::contains), "the game loads none of the items'");
        plain.addAll(LightPipelines.items());
        //?}
        return plain;
    }

    /** The pipelines drawing lights through their masks, asked for in play. */
    static List<RenderPipeline> masked() {
        return DepthGpu.Masked.FORMS.stream().flatMap(form -> LightPipelines.masked(form).stream()).distinct().toList();
    }

    @Test
    void onlyThePipelinesDrawingMasksReadThemAndTheGameLoadsNone() {
        List<RenderPipeline> masked = masked();
        assertEquals(12, masked.stream().map(LightPipelinesTest::defines).distinct().count(), "so few programs");
        for (RenderPipeline pipeline : masked) {
            assertTrue(defines(pipeline).containsAll(List.of(ShaderContract.MASKS_DEFINE,
                ShaderContract.WRAPPING_DEFINE)));
            assertTrue(LightPipelines.samplers(pipeline).contains(ShaderContract.MASK_SAMPLER));
        }
        for (RenderPipeline pipeline : LightPipelines.all()) {
            assertFalse(masked.contains(pipeline) || defines(pipeline).contains(ShaderContract.MASKS_DEFINE));
        }
    }

    @Test
    void eachMaskedFormMeetsTheMarksAsThePassItReplaces() {
        for (DepthGpu.Masked form : DepthGpu.Masked.FORMS) {
            List<RenderPipeline> masked = LightPipelines.masked(form);
            List<RenderPipeline> replaced = form.shading() == null ? second(form.half()) : first(form);
            assertEquals(replaced.stream().map(LightPipelinesTest::meeting).toList(),
                masked.stream().map(LightPipelinesTest::meeting).toList(), form.toString());
            assertEquals(replaced.stream().map(pipeline -> with(defines(pipeline))).toList(),
                masked.stream().map(LightPipelinesTest::defines).toList(), form.toString());
        }
    }

    /** The pipelines drawing the first pass of a frame of that form without masks, but for the composite. */
    private static List<RenderPipeline> first(DepthGpu.Masked form) {
        DepthGpu.VolumeRead reads = DepthGpu.VolumeRead.WRAPPING;
        return form.half() ? List.of(LightPipelines.half(form.shading(), reads, DepthGpu.HalfStep.KEEP),
            LightPipelines.half(form.shading(), reads, DepthGpu.HalfStep.FILL))
            : List.of(LightPipelines.firstPass(form.shading(), reads));
    }

    private static List<RenderPipeline> second(boolean half) {
        DepthGpu.VolumeRead reads = DepthGpu.VolumeRead.WRAPPING;
        return half ? LightPipelines.translucentHalf(reads) : List.of(LightPipelines.translucents(reads));
    }

    /** Whether a pipeline keeps some pixels, draws against marks, writes them, and fills past them. */
    private static List<Boolean> meeting(RenderPipeline pipeline) {
        return List.of(LightPipelines.keepsHalf(pipeline), LightPipelines.drawsAgainstMarks(pipeline),
            LightPipelines.writesMarks(pipeline), LightPipelines.fillsHalf(pipeline));
    }

    private static Set<String> with(Set<String> defines) {
        Set<String> masked = new HashSet<>(defines);
        masked.add(ShaderContract.MASKS_DEFINE);
        return masked;
    }

    @Test
    void eachVariantNamesWhatItsShaderDeclares() throws IOException {
        List<RenderPipeline> variants = Stream.concat(plain().stream(), masked().stream())
            .filter(pipeline -> pipeline.getLocation().getPath().startsWith(VARIANTS)).toList();
        for (DepthGpu.VolumeRead reads : DepthGpu.VolumeRead.values()) {
            assertTrue(variants.contains(LightPipelines.translucents(reads))
                && variants.containsAll(LightPipelines.translucentHalf(reads)),
                "the second pass and every pass of it at half the resolution are found, reading volumes " + reads);
            for (DepthGpu.Shading shading : DepthGpu.Shading.values()) {
                assertTrue(variants.containsAll(List.of(LightPipelines.firstPass(shading, reads),
                    LightPipelines.half(shading, reads, DepthGpu.HalfStep.KEEP),
                    LightPipelines.half(shading, reads, DepthGpu.HalfStep.COMPOSITE),
                    LightPipelines.half(shading, reads, DepthGpu.HalfStep.OWN_SKIP_COMPOSITE),
                    LightPipelines.half(shading, reads, DepthGpu.HalfStep.FILL))),
                    "the first pass and every pass at half the resolution are found, " + shading + ", reading volumes "
                    + reads);
            }
        }
        for (RenderPipeline variant : variants) {
            Set<String> flags = defines(variant);
            ShaderDeclarations vertex = ShaderDeclarations.of(SHADER + ".vsh", flags);
            boolean once = flags.contains(ShaderContract.STAND_IN_DEFINE)
                && !flags.contains(ShaderContract.SURFACE_PER_LIGHT_DEFINE);
            assertEquals(once, vertex.wordsReached().contains("LUMINEL_QUAD_NEAR_DEPTH"),
                variant.getLocation().toString());
            assertNamesWhatItsStagesAsk(variant, vertex, ShaderDeclarations.of(SHADER + ".fsh", flags));
        }
    }

    @Test
    void theHandsPipelineNamesWhatItsShaderDeclares() throws IOException {
        RenderPipeline hand = LightPipelines.handLight();
        assertNamesWhatItsStagesAsk(hand, ShaderDeclarations.of(HAND_SHADER, defines(hand)));
    }

    /** The pipelines of the lights' beams in the air, in the order drawn. */
    static final List<RenderPipeline> HAZES = List.of(LightPipelines.HAZE_DEPTHS, LightPipelines.HAZE,
        LightPipelines.HAZE_RICH, LightPipelines.HAZE_PICTURE, LightPipelines.HAZE_BY_ALPHA);

    /**
     * The pipelines of the lights' beams in the air name what their shaders declare and bind what they name; neither
     * is registered, so the game compiles them only as a beam is first drawn.
     */
    @Test
    void theHazesPipelinesNameWhatTheirShadersDeclare() throws IOException {
        List<String> shaders = List.of("haze_depths.fsh", "haze.fsh", "haze.fsh", "haze_composite.fsh",
            "haze_composite.fsh");
        for (int at = 0; at < HAZES.size(); at++) {
            RenderPipeline pipeline = HAZES.get(at);
            String name = pipeline.getLocation().toString();
            assertNamesWhatItsStagesAsk(pipeline, ShaderDeclarations.of("haze.vsh", defines(pipeline)),
                ShaderDeclarations.of(shaders.get(at), defines(pipeline)));
            Set<String> bound = new HashSet<>(LightPipelines.samplers(pipeline));
            bound.addAll(LightPipelines.unread(pipeline));
            assertEquals(namedSamplers(pipeline), bound, name);
            assertFalse(LightPipelines.all().contains(pipeline), name);
            assertEquals(at > 0, blended(pipeline), name + ": the depths are written as they are");
            assertEquals(at < 3, writesAlpha(pipeline), name + ": the picture's alpha is left as it is");
        }
    }
    //? if >=26.3 {

    /*@Test
    void thePicturesAlphaIsEmptiedAndFilledAlone() {
        for (RenderPipeline alpha : List.of(LightPipelines.ALPHA_EMPTIED, LightPipelines.ALPHA_FILLED)) {
            assertEquals(ColorTargetState.WRITE_ALPHA, colorTarget(alpha).writeMask(), alpha.toString());
            assertEquals(alpha == LightPipelines.ALPHA_EMPTIED, blended(alpha), alpha.toString());
            assertFalse(LightPipelines.all().contains(alpha), alpha.toString());
        }
    }
    *///?}

    /**
     * A vertex shader handing on a matrix hands on nothing else: on Vulkan 26.2 numbers a shader's outputs one by one,
     * whatever location they name, though a matrix takes four, so the next would lie inside it.
     */
    @Test
    void aMatrixIsHandedOnAlone() throws IOException {
        for (String shader : List.of("depth_lights.vsh", "haze.vsh", "lit_quads.vsh", "particle.vsh")) {
            List<String> outputs = ShaderDeclarations.coreFile(shader).lines().map(String::strip)
                .filter(line -> line.matches("(layout\\(.*\\) )?(flat )?out \\w+ \\w+;")).toList();
            assertFalse(outputs.isEmpty(), shader);
            assertTrue(outputs.size() == 1 || outputs.stream().noneMatch(output -> output.contains(" mat")),
                shader + " hands on " + outputs);
        }
    }

    /** Pieces of blocks and items are drawn by pipelines of their own, marked as particles are, by their own shader. */
    @Test
    void piecesTakeTheirOwnPipelines() {
        //? if >=26.4 {
        /*RenderPipeline opaque = PipelineLayouts.particle(false);
        RenderPipeline translucent = PipelineLayouts.particle(true);
        *///?} else {
        RenderPipeline opaque = RenderPipelines.OPAQUE_PARTICLE;
        RenderPipeline translucent = RenderPipelines.TRANSLUCENT_PARTICLE;
        //?}
        for (RenderPipeline game : List.of(opaque, translucent)) {
            for (boolean beforeLights : new boolean[] {false, true}) {
                RenderPipeline particles = LightPipelines.particles(game, beforeLights, false);
                RenderPipeline pieces = LightPipelines.particles(game, beforeLights, true);
                assertFalse(defines(particles).contains(ShaderContract.PIECES_DEFINE));
                assertTrue(defines(pieces).contains(ShaderContract.PIECES_DEFINE));
                assertEquals(LightPipelines.marks(particles), LightPipelines.marks(pieces));
                assertTrue(LightPipelines.all().containsAll(List.of(particles, pieces)));
            }
        }
    }

    /** Mods' quads' pipelines, fogged or not, name the texture their shaders sample and the blocks they import. */
    @Test
    void theQuadsPipelinesNameWhatTheirShadersDeclare() throws IOException {
        for (RenderPipeline quads : List.of(LightPipelines.quads(true), LightPipelines.quads(false))) {
            ShaderDeclarations vertex = ShaderDeclarations.of(QUADS_SHADER + ".vsh", defines(quads));
            ShaderDeclarations fragment = ShaderDeclarations.of(QUADS_SHADER + ".fsh", defines(quads));
            String name = quads.getLocation().toString();
            assertEquals(samplers(vertex, fragment), namedSamplers(quads), name);
            assertTrue(namedBlocks(quads).containsAll(blocks(vertex, fragment)), name);
        }
    }

    /**
     * The light shader's, the hand's and the particles' pipelines, those they read bound and those they declare
     * unread given the white texel, apart; mods' quads bind none of Luminel's samplers.
     */
    @Test
    void eachPassBindsTheSamplersItsPipelineNames() {
        Set<String> luminels = new HashSet<>(ShaderContract.samplers(true));
        luminels.add(ShaderContract.DEPTH_BEFORE_SAMPLER);
        luminels.add(ShaderContract.HALF_LIGHT_SAMPLER);
        List<RenderPipeline> quads = List.of(LightPipelines.quads(true), LightPipelines.quads(false));
        for (RenderPipeline pipeline : plain()) {
            String name = pipeline.getLocation().toString();
            if (quads.contains(pipeline)) {
                assertEquals(null, LightPipelines.samplers(pipeline), name);
                continue;
            }
            Set<String> named = namedSamplers(pipeline);
            named.retainAll(luminels);
            Set<String> bound = new HashSet<>(LightPipelines.samplers(pipeline));
            bound.addAll(LightPipelines.unread(pipeline));
            assertEquals(named, bound, name);
            assertTrue(LightPipelines.unread(pipeline).stream().noneMatch(LightPipelines.samplers(pipeline)::contains),
                name + " reads none of the samplers it declares unread");
        }
    }

    /**
     * The pass keeping pixels at half the resolution writes all four channels unblended, alpha holding each one's code,
     * into the half target's format, and is the one pipeline drawing there; the passes putting them together, lean or
     * letting go a light's own block's pixels too, each the same for every shader, and those filling in the pixels
     * they leave write the finished color unblended into the main target, its alpha left alone, the first two writing
     * the marks every pixel passing and the others tested against them, writing none; the second pass's keeps its
     * pixels alike and puts them together screened into the target, against no marks; no other pipeline of the light
     * shader tests depth.
     */
    @Test
    void theHalfPassesWriteWhatTheirTargetsHold() {
        RenderPipeline composite = LightPipelines.half(DepthGpu.Shading.PLAIN, DepthGpu.VolumeRead.PLAIN,
            DepthGpu.HalfStep.COMPOSITE);
        RenderPipeline ownSkip = LightPipelines.half(DepthGpu.Shading.PLAIN, DepthGpu.VolumeRead.PLAIN,
            DepthGpu.HalfStep.OWN_SKIP_COMPOSITE);
        for (DepthGpu.VolumeRead reads : DepthGpu.VolumeRead.values()) {
            for (DepthGpu.Shading shading : DepthGpu.Shading.values()) {
                RenderPipeline kept = LightPipelines.half(shading, reads, DepthGpu.HalfStep.KEEP);
                RenderPipeline fill = LightPipelines.half(shading, reads, DepthGpu.HalfStep.FILL);
                assertEquals(composite, LightPipelines.half(shading, reads, DepthGpu.HalfStep.COMPOSITE),
                    "one pipeline puts the kept pixels together for every shader");
                assertEquals(ownSkip, LightPipelines.half(shading, reads, DepthGpu.HalfStep.OWN_SKIP_COMPOSITE),
                    "and one letting go a light's own block's pixels too");
                String name = kept.getLocation().toString();
                assertTrue(LightPipelines.keepsHalf(kept) && !blended(kept) && writesAlpha(kept)
                    && !LightPipelines.drawsAgainstMarks(kept), name);
                name = fill.getLocation().toString();
                assertFillShader(LightPipelines.firstPass(shading, reads), fill);
                assertTrue(LightPipelines.fillsHalf(fill) && !blended(fill) && !writesAlpha(fill)
                    && depthTest(fill).equals("greater, unwritten"), name);
                //? if >=26.2 {
                /*assertEquals(LightPipelines.HALF_FORMAT, format(kept), kept.getLocation().toString());
                assertEquals(LightPipelines.TARGET_FORMAT, format(fill), name);
                *///?}
            }
        }
        Set<String> ownSkipDefines = defines(composite);
        ownSkipDefines.add(ShaderContract.OWN_SKIP_DEFINE);
        assertEquals(ownSkipDefines, defines(ownSkip), "the two composites part by the skip's define alone");
        for (RenderPipeline together : List.of(composite, ownSkip)) {
            String name = together.getLocation().toString();
            assertTrue(LightPipelines.drawsAgainstMarks(together) && LightPipelines.writesMarks(together)
                && !LightPipelines.fillsHalf(together) && !LightPipelines.keepsHalf(together) && !blended(together)
                && !writesAlpha(together) && depthTest(together).equals("every pixel, written"), name);
            //? if >=26.2
            /*assertEquals(LightPipelines.TARGET_FORMAT, format(together), name);*/
        }
        assertTranslucentHalfWritesWhatItsTargetsHold();
        long keeping = LightPipelines.all().stream().filter(LightPipelines::keepsHalf).count();
        assertEquals((DepthGpu.Shading.values().length + 1 + 2 * SPLIT_SHADINGS.size())
            * DepthGpu.VolumeRead.values().length, keeping,
            "those, the second pass's and a frame split by distance's alone draw into the half target");
        for (RenderPipeline pipeline : LightPipelines.all()) {
            if (pipeline.getLocation().getPath().startsWith(VARIANTS) && !LightPipelines.drawsAgainstMarks(pipeline)) {
                assertEquals("none", depthTest(pipeline), pipeline.getLocation().toString());
            }
        }
    }

    /** A fill needs its own shader only where it must do the blend itself. */
    private static void assertFillShader(RenderPipeline whole, RenderPipeline fill) {
        String name = fill.getLocation().toString();
        assertEquals(blended(whole), defines(fill).contains(ShaderContract.HALF_FILL_DEFINE), name);
        if (!blended(whole)) {
            assertEquals(whole.getShaderDefines(), fill.getShaderDefines(), name);
        }
    }

    /**
     * A frame split by distance draws its near pixels by the once variant, its quad nearer, writing the marks every
     * pixel passing, then the rest by the per-light variant short of every mark, writing none, both unblended, at full
     * into the target and at half keeping only some pixels into the half target, writing alpha there. Each shares
     * its shaders with the corresponding unsplit pass.
     */
    @Test
    void aFrameSplitByDistanceDrawsNearOnceThenTheRestShortOfTheMarks() {
        for (DepthGpu.Shading shading : SPLIT_SHADINGS) {
            for (DepthGpu.VolumeRead reads : DepthGpu.VolumeRead.values()) {
                assertSplit(shading, reads, false);
                assertSplit(shading, reads, true);
            }
        }
    }

    /** Holds the two pipelines of a frame split by distance by that shader to what the test above says. */
    private static void assertSplit(DepthGpu.Shading shading, DepthGpu.VolumeRead reads, boolean half) {
        List<RenderPipeline> split = LightPipelines.split(shading, reads, half);
        RenderPipeline near = split.get(0);
        RenderPipeline far = split.get(1);
        for (RenderPipeline pipeline : split) {
            String name = pipeline.getLocation().toString();
            //? if >=26.4 {
            /*GpuFormat color = half ? LightPipelines.HALF_FORMAT : LightPipelines.TARGET_FORMAT;
            assertEquals(List.of(color, GpuFormat.D32_FLOAT),
                PipelineLayouts.layout(pipeline).attachmentFormats(), name);
            *///?}
            assertTrue(LightPipelines.drawsAgainstMarks(pipeline) && !blended(pipeline)
                && LightPipelines.keepsHalf(pipeline) == half && writesAlpha(pipeline) == half
                && defines(pipeline).contains(ShaderContract.HALF_LIGHT_DEFINE) == half, name);
        }
        assertTrue(LightPipelines.writesMarks(near) && depthTest(near).equals("every pixel, written"),
            near.getLocation().toString());
        assertTrue(!LightPipelines.writesMarks(far) && depthTest(far).equals("less, unwritten"),
            far.getLocation().toString());
        assertEquals(unsplit(shading.once(), reads, half).getShaderDefines(), near.getShaderDefines());
        assertEquals(unsplit(shading, reads, half).getShaderDefines(), far.getShaderDefines());
    }

    private static RenderPipeline unsplit(DepthGpu.Shading shading, DepthGpu.VolumeRead reads, boolean half) {
        return half ? LightPipelines.half(shading, reads, DepthGpu.HalfStep.KEEP)
            : LightPipelines.firstPass(shading, reads);
    }

    /** The half target is cleared to no light and a code of 0, so a pixel no pass keeps reads as no light reached. */
    @Test
    void theHalfTargetIsClearedToNoPixelKept() {
        //? if <26.2 {
        assertEquals(0, DepthLightRenderer.NOTHING_KEPT, "no light, and a code of 0 in alpha");
        //?} else {
        /*Vector4fc cleared = DepthLightRenderer.NOTHING_KEPT;
        assertTrue(cleared.x() == 0F && cleared.y() == 0F && cleared.z() == 0F && cleared.w() == 0F,
            "no light, and a code of 0 in alpha: " + cleared);
        *///?}
    }

    /**
     * The second pass at half the resolution: its pixels kept as the first pass's are, then put together and screened
     * into the target, as the whole pass is, against no marks, by a pipeline reading what the whole pass reads and the
     * kept pixels.
     */
    private static void assertTranslucentHalfWritesWhatItsTargetsHold() {
        for (DepthGpu.VolumeRead reads : DepthGpu.VolumeRead.values()) {
            List<RenderPipeline> half = LightPipelines.translucentHalf(reads);
            RenderPipeline kept = half.get(0);
            RenderPipeline composite = half.get(1);
            assertTrue(half.size() == 2 && LightPipelines.keepsHalf(kept) && !blended(kept) && writesAlpha(kept)
                && !LightPipelines.drawsAgainstMarks(kept), kept.getLocation().toString());
            String name = composite.getLocation().toString();
            assertTrue(!LightPipelines.keepsHalf(composite) && !LightPipelines.drawsAgainstMarks(composite)
                && blended(composite) && !writesAlpha(composite) && depthTest(composite).equals("none")
                && LightPipelines.samplers(composite).equals(Set.copyOf(ShaderContract.translucentCompositeSamplers()))
                && blended(LightPipelines.translucents(reads)), name);
            //? if >=26.2 {
            /*assertEquals(LightPipelines.HALF_FORMAT, format(kept), kept.getLocation().toString());
            assertEquals(LightPipelines.TARGET_FORMAT, format(composite), name);
            *///?}
        }
    }

    /**
     * The first pass at full resolution is screened into the scene by the plain shader alone: the sky path and the
     * stand-in shader write each pixel's finished color, as the sky's light yielding and a stand-in's block's light
     * taken out darken the scene, which no blend can; the sky path reads no second grid.
     */
    @Test
    void theSkyPathAndTheStandInsWriteTheFinishedColor() {
        for (DepthGpu.VolumeRead reads : DepthGpu.VolumeRead.values()) {
            for (DepthGpu.Shading shading : DepthGpu.Shading.values()) {
                RenderPipeline whole = LightPipelines.firstPass(shading, reads);
                assertEquals(shading == DepthGpu.Shading.PLAIN, blended(whole), whole.getLocation().toString());
                assertEquals(shading.standsIn(),
                    LightPipelines.samplers(whole).contains(ShaderContract.GAME_LIGHT_WITHOUT_SAMPLER),
                    whole.getLocation() + " reads the second grid only standing in");
            }
        }
    }

    private static boolean blended(RenderPipeline pipeline) {
        //? if <26.1 {
        return pipeline.getBlendFunction().isPresent();
        //?} else
        /*return colorTarget(pipeline).blendFunction().isPresent();*/
    }

    /**
     * How a pipeline tests depth: "none", "every pixel" or "greater", with whether it writes it, as the marks the half
     * resolution's passes draw against ask.
     */
    private static String depthTest(RenderPipeline pipeline) {
        //? if <26.1 {
        String test = switch (pipeline.getDepthTestFunction()) {
            case NO_DEPTH_TEST -> "none";
            case LEQUAL_DEPTH_TEST -> "every pixel";
            case GREATER_DEPTH_TEST -> "greater";
            case LESS_DEPTH_TEST -> "less";
            default -> pipeline.getDepthTestFunction().toString();
        };
        return test.equals("none") ? test : test + (pipeline.isWriteDepth() ? ", written" : ", unwritten");
        //?} else {
        /*DepthStencilState state = pipeline.getDepthStencilState();
        if (state == null) {
            return "none";
        }
        String test = switch (state.depthTest()) {
            case ALWAYS_PASS -> "every pixel";
            case GREATER_THAN -> "greater";
            case LESS_THAN -> "less";
            default -> state.depthTest().toString();
        };
        return test + (state.writeDepth() ? ", written" : ", unwritten");
        *///?}
    }

    private static boolean writesAlpha(RenderPipeline pipeline) {
        //? if <26.1 {
        return pipeline.isWriteAlpha();
        //?} else
        /*return colorTarget(pipeline).writeAlpha();*/
    }
    //? if >=26.4 {

    /*private static GpuFormat format(RenderPipeline pipeline) {
        return PipelineLayouts.layout(pipeline).attachmentFormats().getFirst();
    }
    *///?} else if >=26.2 {

    /*private static GpuFormat format(RenderPipeline pipeline) {
        return colorTarget(pipeline).format();
    }
    *///?}
    //? if >=26.1 && <26.3 {

    /*private static ColorTargetState colorTarget(RenderPipeline pipeline) {
        return pipeline.getColorTargetState();
    }
    *///?}
    //? if >=26.3 {

    /*private static ColorTargetState colorTarget(RenderPipeline pipeline) {
        return pipeline.getColorTargetStates().getFirst();
    }
    *///?}

    /** Nothing handed for a sampler a pipeline reads fails naming both; a pipeline never named has no unread one. */
    @Test
    void aSamplerReadButHandedNothingNamesItself() {
        RenderPipeline second = LightPipelines.translucents(DepthGpu.VolumeRead.PLAIN);
        IllegalStateException fault = assertThrows(IllegalStateException.class,
            () -> LightPipelines.bound(second, ShaderContract.DEPTH_SAMPLER, null));
        assertTrue(fault.getMessage().contains(second.getLocation().toString())
            && fault.getMessage().contains(ShaderContract.DEPTH_SAMPLER), fault.getMessage());
        assertEquals("view", LightPipelines.bound(second, ShaderContract.DEPTH_SAMPLER, "view"));
        assertEquals(Set.of(), LightPipelines.unread(LightPipelines.quads(true)));
    }

    /** Holds the blocks and samplers a pipeline names to those its stages declare and ask for. */
    private static void assertNamesWhatItsStagesAsk(RenderPipeline pipeline, ShaderDeclarations... stages) {
        String name = pipeline.getLocation().toString();
        assertEquals(blocks(stages), namedBlocks(pipeline), name);
        assertEquals(samplers(stages), namedSamplers(pipeline), name);
    }

    /** The defines a pipeline gives its shaders, flags and values alike. */
    private static Set<String> defines(RenderPipeline pipeline) {
        Set<String> defines = new HashSet<>(pipeline.getShaderDefines().flags());
        defines.addAll(pipeline.getShaderDefines().values().keySet());
        return defines;
    }

    /** The blocks the stages declare, those of the game's includes among them. */
    private static Set<String> blocks(ShaderDeclarations... stages) {
        Set<String> blocks = new HashSet<>();
        for (ShaderDeclarations stage : stages) {
            blocks.addAll(stage.blocks());
            stage.gameImports().forEach(file -> blocks.addAll(gameBlocks(file)));
        }
        return blocks;
    }

    private static Set<String> gameBlocks(String file) {
        assertNotNull(GAME_BLOCKS.get(file), "the game's " + file);
        return GAME_BLOCKS.get(file);
    }

    /** The samplers the stages ask the pipeline to name. */
    private static Set<String> samplers(ShaderDeclarations... stages) {
        Set<String> samplers = new HashSet<>();
        for (ShaderDeclarations stage : stages) {
            samplers.addAll(stage.samplersNamed());
        }
        return samplers;
    }

    /** The uniform blocks a pipeline names, as its version keeps them. */
    private static Set<String> namedBlocks(RenderPipeline pipeline) {
        //? if <26.2 {
        return pipeline.getUniforms().stream().filter(uniform -> uniform.type() == UniformType.UNIFORM_BUFFER)
            .map(RenderPipeline.UniformDescription::name).collect(Collectors.toSet());
        //?} else
        /*return named(pipeline, UniformType.UNIFORM_BUFFER);*/
    }

    /** The samplers a pipeline names, as its version keeps them. */
    private static Set<String> namedSamplers(RenderPipeline pipeline) {
        //? if <26.2 {
        return new HashSet<>(pipeline.getSamplers());
        //?}
        //? if >=26.2 && <26.3
        /*return new HashSet<>(BindGroupLayout.flattenSamplers(pipeline.getBindGroupLayouts()));*/
        //? if >=26.3
        /*return named(pipeline, UniformType.COMBINED_IMAGE_SAMPLER);*/
    }
    //? if >=26.2 {

    /*private static Set<String> named(RenderPipeline pipeline, UniformType type) {
        return BindGroupLayout.flattenUniforms(pipeline.getBindGroupLayouts()).stream()
            .filter(uniform -> uniform.type() == type).map(BindGroupLayout.UniformDescription::name)
            .collect(Collectors.toSet());
    }
    *///?}
}
//?}
