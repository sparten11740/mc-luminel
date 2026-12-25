package dev.luminel.render;

import dev.luminel.backend.Frame;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.stream.Stream;
import org.joml.Matrix4fc;

/**
 * What a version's GPU API does for our renderer ({@link DepthLights}), which keeps the lights' state and runs each
 * frame's sequence on it: textures made and written, uniform blocks written, the scene copied, the pass drawn and
 * timed, and drawn again over translucent geometry where the version draws that later. Everything else is the same on
 * every version.
 */
public interface DepthGpu {
    /** An RGBA8 texture of the renderer's, clamped to its edges. */
    interface Texture {
        /** Writes a rectangle of a mip level's texels, its rows one after another. */
        void write(int level, int x, int y, int width, int height, ByteBuffer texels);

        /** Writes a rectangle of the first level's, a texture's one level unless made with more. */
        default void write(int x, int y, int width, int height, ByteBuffer texels) {
            write(0, x, y, width, height, texels);
        }

        /** Frees the texture. */
        void close();
    }

    /**
     * How a frame's pass reads the lights' volumes, by the most any volume written asks of it: plain; partial, a
     * volume holding a block filled in part ({@link ShaderContract#PARTIAL_DEFINE}); or wrapping too, a cell of one
     * keeping its share by side ({@link ShaderContract#WRAPPING_DEFINE}). Each is drawn by the shader holding that code
     * alone.
     */
    enum VolumeRead {
        PLAIN, PARTIAL, WRAPPING
    }

    /**
     * Which shader draws a frame's first pass: the plain one, screened into the scene; the sky path, for a frame whose
     * game light round the camera holds sky light, which yields to the lights, and with no light standing in
     * ({@link ShaderContract#SKY_YIELD_DEFINE}); or the stand-in shader, for a frame with a light standing in, and its
     * variant for a frame in which one still fades ({@link ShaderContract#STAND_IN_FADING_DEFINE}), each with a variant
     * working a pixel's surface out for each light, for a frame whose lights may show on one surface apart
     * ({@link ShaderContract#SURFACE_PER_LIGHT_DEFINE}). All but the plain one write each pixel's finished color,
     * unblended.
     */
    enum Shading {
        PLAIN("plain", "", List.of()),
        SKY_YIELD("sky", "_sky", List.of(ShaderContract.SKY_YIELD_DEFINE)),
        STAND_IN("stand-in", "_stand_in", List.of(ShaderContract.STAND_IN_DEFINE)),
        STAND_IN_PER_LIGHT("stand-in per light", "_stand_in_per_light",
            List.of(ShaderContract.STAND_IN_DEFINE, ShaderContract.SURFACE_PER_LIGHT_DEFINE)),
        STAND_IN_FADING("stand-in fading", "_stand_in_fading",
            List.of(ShaderContract.STAND_IN_DEFINE, ShaderContract.STAND_IN_FADING_DEFINE)),
        STAND_IN_FADING_PER_LIGHT("stand-in fading per light", "_stand_in_fading_per_light",
            List.of(ShaderContract.STAND_IN_DEFINE, ShaderContract.STAND_IN_FADING_DEFINE,
                ShaderContract.SURFACE_PER_LIGHT_DEFINE));

        /** What the status calls it. */
        final String said;
        /** What its programs' names add to the light shader's, before how they read the volumes and their form. */
        final String program;
        /** The light shader's defines it draws by. */
        final List<String> defines;

        Shading(String said, String program, List<String> defines) {
            this.said = said;
            this.program = program;
            this.defines = defines;
        }

        /** Whether it is the stand-in shader, which reads the game's light without the blocks lights stand in for. */
        boolean standsIn() {
            return defines.contains(ShaderContract.STAND_IN_DEFINE);
        }

        /** Whether the shader itself writes the finished color, so the fill needs no extra blend. */
        boolean writesColor() {
            return this == SKY_YIELD || standsIn();
        }

        /** Its variant working a pixel's surface out once, which draws the near pixels of a frame split by distance. */
        public Shading once() {
            return switch (this) {
                case STAND_IN_PER_LIGHT -> STAND_IN;
                case STAND_IN_FADING_PER_LIGHT -> STAND_IN_FADING;
                default -> this;
            };
        }
    }

    /**
     * The draws of a first pass shading only some pixels, in order: keeping every spacing-th pixel of every
     * spacing-th row in a target as much smaller, the half target, so named as 2 was once the only spacing; putting
     * them together into the target's color, one draw for every shader, marking in a depth of its own each pixel none
     * of the kept ones round it lies on the surface of ({@link ShaderContract#HALF_COMPOSITE_DEFINE}), or by the
     * composite letting go a light's own block's too ({@link ShaderContract#OWN_SKIP_DEFINE}); and shading those whole
     * ({@link ShaderContract#HALF_FILL_DEFINE}).
     */
    enum HalfStep {
        KEEP, COMPOSITE, OWN_SKIP_COMPOSITE, FILL
    }

    /**
     * A form of the light shader drawing lights through their masks: its first pass, or for no shading its second, at
     * only some pixels or every one. Of the ways to read the volumes there is only the one that reads every frame's,
     * and of the stand-in shaders the two working surfaces out for each light, fading and not, so that few programs are
     * compiled: a frame with a mask is not split by distance, which costs it more than it saves.
     */
    record Masked(Shading shading, boolean half) {
        /** Every form there is. */
        static final List<Masked> FORMS = Stream.of(Shading.STAND_IN_PER_LIGHT, Shading.STAND_IN_FADING_PER_LIGHT,
            Shading.SKY_YIELD, Shading.PLAIN, null)
            .flatMap(shading -> Stream.of(new Masked(shading, false), new Masked(shading, true))).toList();

        public Masked {
            shading = shading == Shading.STAND_IN ? Shading.STAND_IN_PER_LIGHT
                : shading == Shading.STAND_IN_FADING ? Shading.STAND_IN_FADING_PER_LIGHT : shading;
        }

        /** The form drawing its frames until its own programs are there: a fade's the one without; else itself. */
        Masked meanwhile() {
            return shading == Shading.STAND_IN_FADING_PER_LIGHT ? new Masked(Shading.STAND_IN_PER_LIGHT, half) : this;
        }
    }

    /**
     * The textures a pass reads besides the scene, the depth and the game's lightmap, the game's light without the
     * blocks lights stand in for read by the stand-in shader alone; surfaces and palette are the blocks' own colors
     * ({@link LevelSurfaces}); masks the images lights shine through ({@link MaskImages}), null until the first is
     * up, and masked the form of the programs drawing them ({@link Masked}), null for a pass drawn by the others; how
     * it reads the lights' volumes; which shader draws its first pass; whether its first pass is split by distance
     * ({@code split}): the pixels its shader's once variant draws ({@link Shading#once}), those nearer than
     * {@link LightBlocks#ONCE_WITHIN}, marked in a depth of their own, and the rest by the shader itself where none is
     * marked; how far apart the pixels it shades lie ({@link LightDetail#spacing}); and the step putting its kept
     * pixels together there ({@link OwnBlocks#composite}).
     */
    record Pass(Texture volumes, Texture tiles, Texture gameLight, Texture gameLightWithout, Texture surfaces,
        Texture palette, Texture masks, Masked masked, VolumeRead reads, Shading shading, boolean split, int spacing,
        HalfStep composite) {
        /** Whether it shades only some pixels, keeping them in the half target. */
        public boolean half() {
            return spacing > 1;
        }

        /** Whether the frame has a light standing in, drawn unblended by the stand-in shader. */
        public boolean standIn() {
            return shading.standsIn();
        }

        /**
         * What a sampler of {@link ShaderContract#particleSamplers} reads in this pass; the game's light for the light
         * without stand-ins where none stands in.
         */
        public Texture particleTexture(String sampler) {
            return switch (sampler) {
                case ShaderContract.TILE_SAMPLER -> tiles;
                case ShaderContract.VOLUME_SAMPLER -> volumes;
                case ShaderContract.GAME_LIGHT_SAMPLER -> gameLight;
                case ShaderContract.GAME_LIGHT_WITHOUT_SAMPLER -> standIn() ? gameLightWithout : gameLight;
                default -> throw new IllegalArgumentException("No texture in the pass for the sampler " + sampler);
            };
        }
    }

    /** What draws the beams of lights in the air, or null on a version that cannot yet. */
    default HazeGpu haze() {
        return null;
    }

    /** Whether this version's shader reads the ships' shadows' block ({@link ShaderContract.Block#SHIP_SHADOWS}). */
    boolean shipShadows();

    /** The depth where nothing was drawn: 1, or 0 where the game draws depth reversed. */
    float farDepth();

    /** Whether the depth buffer holds clip-space depth as it is, from 0 to 1, rather than moved there from -1..1. */
    boolean depthZeroToOne();

    /** The GPU's subpixel bits and depth format as far as its device says them, read as the first frame is readied. */
    GpuFacts facts();

    /**
     * The projection the level is drawn through this frame, view bobbing and the screen's effects in it, by which the
     * lights wholly past the screen's sides are left out; null where the version cannot say.
     */
    Matrix4fc levelProjection();

    /**
     * Whether a frame's lights can be drawn into its target now: its color and depth are there and the shaders are
     * loaded. Asked before anything of the frame is written.
     */
    boolean ready(Frame frame);

    /** Makes a texture, read with linear filtering between its texels or texel by texel. */
    Texture texture(String label, int width, int height, boolean linear);

    /** The programs drawing lights through their masks. */
    MaskedPrograms<?> maskedPrograms();

    /** Makes a texture of so many mip levels, read with linear filtering within a level and between two. */
    Texture mippedTexture(String label, int width, int height, int levels);

    /**
     * Writes a uniform block for this frame's pass, as far as {@code written} holds it; a block a frame leaves
     * unwritten is drawn as last written.
     */
    void write(ShaderContract.Block block, ByteBuffer written);

    /**
     * Readies the target's color for the pass to sample. Reading in place requires the game's permission, a
     * texture barrier and a shader that reads only its own pixel. Otherwise the pass reads a copy.
     */
    void readyScene(Frame frame);

    /**
     * Whether the device refused the target the first pass keeps its pixels in where it shades only some, so that pass
     * shades at full for the rest of the session.
     */
    default boolean halfRefused() {
        return false;
    }

    /** The shading a first pass asked for {@code shading} is drawn by: that, or what this device falls back to. */
    default Shading drawnBy(Shading shading) {
        return shading;
    }

    /**
     * Draws the lights' quad into the target's color, from the blocks written and the textures given; at only
     * some pixels, and split by distance, where the pass asks and the shaders and targets for it are there, saying how
     * it drew, or null when the pass has no complete set of pipelines.
     */
    Drawn draw(Frame frame, Pass pass);

    /** How a first pass was drawn: at only some pixels ({@link Pass#half}) or every one, split by distance or not. */
    record Drawn(boolean half, boolean split) {
    }

    /**
     * Draws mods' quads over the lit picture, each four corners laid out as {@code EngineSide.corners} gives them, run
     * by run, each run's quads sampling its texture or a white texel, filtered premultiplied, times the corners' color:
     * blended ONE, ONE_MINUS_SRC_ALPHA, tested against the scene's depth without writing it, seen from both sides, and
     * faded by the game's fog if {@code fogged}. Overlay quads are tested against the depth of the translucent geometry
     * too, which is its own target's, kept by {@link #keepTranslucentDepth}, where {@link #translucentsComposited}.
     */
    void drawQuads(Frame frame, ByteBuffer corners, List<QuadRun> runs, boolean fogged, boolean overlay);

    /**
     * Whether translucent geometry is drawn into a target of its own that the game composites onto the main one once
     * the level is drawn, as with Fabulous graphics before 26.3: the main target's depth never holds it.
     */
    boolean translucentsComposited();

    /**
     * Once the translucent terrain is in its own target, in a frame whose overlay quads are drawn once the level is:
     * keeps that target's depth for them, where it would not last until then.
     */
    void keepTranslucentDepth(Frame frame);

    /**
     * Whether the game's transparency by shader is on: Fabulous graphics, which draw translucent geometry into
     * targets of its own, or 26.3's improved transparency.
     */
    boolean shaderTransparency();

    /** Whether the game draws translucent geometry after the lights, so that a second pass can light it. */
    boolean translucentsFollow();

    /**
     * Whether the depth is copied just before the translucent terrain is drawn, where the wiring hands that moment
     * over, rather than at the first pass, so that nothing drawn between the two is taken for translucent.
     */
    boolean copiesDepthBeforeTranslucents();

    /**
     * Whether anything the second pass would light may be drawn this frame, between the depth's copy and that pass,
     * within the reach of the frame's lights: as the game's sections and what else it draws there say where the
     * version reads them, else true.
     */
    boolean translucentsNear(Reaches reaches);

    /**
     * Has the GPU start on what the frame has handed it so far, where the depth's copy, which did, is left out; else
     * the frame may go to it in one piece at its end.
     */
    default void flush() {
    }

    /** Whether the game draws water or stained glass anywhere in view this frame, in a light's reach or not. */
    default boolean translucentTerrainInView() {
        return true;
    }

    /**
     * Copies the target's depth, by which the second pass tells what was drawn since; not where translucent geometry
     * has a target of its own, whose depth is told from the frame's.
     */
    void copyDepth(Frame frame);

    /**
     * Draws the lights' quad again by the shader's translucent variant, screened into the pixels whose depth has come
     * nearer than the copy, from the blocks last written; into the translucent geometry's own target where it has
     * one. Returns the resolution actually drawn, or NONE if the required target or program was unavailable.
     */
    Resolution drawTranslucents(Frame frame, Pass pass);

    /** A skipped translucent pass is distinct from a full-resolution draw. */
    enum Resolution {
        NONE, FULL, HALF
    }

    /**
     * Has the game's particles drawn from now on this frame by Luminel's particle shader, lit by the blocks last
     * written and the textures given, or by the game's own again for null ({@code ParticleLights}).
     */
    void lightParticles(Pass pass);

    /**
     * Where this frame's camera is from the one the blocks were last written for, in blocks, for the particles drawn
     * before the lights' pass, which read the frame before's blocks.
     */
    void particlesSeenFrom(double x, double y, double z);

    /** How many batches of particles Luminel's particle shader has drawn since last asked. */
    int particleBatchesSwapped();

    /**
     * Whether opaque particles have been drawn before the lights' pass, their alpha marked as lit already, since last
     * asked.
     */
    boolean markedParticlesDrawn();

    /**
     * Draws the lightmap the first-person hand is drawn by this frame, the game's with the lights reaching the eye
     * added, from the blocks last written and the textures given, and has the game draw the hand by it; by its own
     * again for null ({@code HandLight}). Returns whether the custom lightmap was drawn.
     */
    boolean lightHand(Pass pass);

    /** How often the game has taken the hand's lightmap in place of its own since last asked. */
    int handLightmapSwaps();

    /** What times the second pass. */
    PassClock translucentClock();

    /** What times the pass, begun before the scene is readied and ended after the quad. */
    PassClock clock();

    /** Frees the copies of the scene and the depth and whatever else it keeps on the GPU, made again when drawn. */
    void release();

    /** Frees its copies of the main target alone, a frame's size each, while nothing has been lit for a while. */
    void releaseCopies();
}
