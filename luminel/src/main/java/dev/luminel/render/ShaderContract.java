package dev.luminel.render;

import java.util.ArrayList;
import java.util.List;

/**
 * The names the light shader and every version's renderer share: its uniform blocks, its samplers and its defines, as
 * the shared shader body ({@code luminel:depth_lights.glsl}) and each tree's shader spell them.
 */
public final class ShaderContract {
    /** The main target's depth, read as a texture. */
    public static final String DEPTH_SAMPLER = "DepthSampler";
    /** A copy of the main target's depth as the first pass found it, which the pass over translucents reads. */
    public static final String DEPTH_BEFORE_SAMPLER = "DepthBeforeSampler";
    /** The main target's color as the level left it, before any light: itself, read in place, or a copy. */
    public static final String SCENE_SAMPLER = "SceneSampler";
    /** The game's lightmap, the color of its own light at each block and sky light level ({@link GameLight}). */
    public static final String LIGHTMAP_SAMPLER = "LightmapSampler";
    /** The game's lightmap without its block light's flicker, which the light shader judges by. */
    public static final String STEADY_LIGHTMAP_SAMPLER = "SteadyLightmapSampler";
    /** The game's own light round the camera, a byte a block ({@link GameLightGrid}). */
    public static final String GAME_LIGHT_SAMPLER = "GameLightSampler";
    /** The game's light without the blocks lights stand in for ({@link StandIns}), laid out as the grid's texture. */
    public static final String GAME_LIGHT_WITHOUT_SAMPLER = "GameLightWithoutSampler";
    /** Each block's entry in the surface palette, laid out as the grid's texture ({@link LevelSurfaces}). */
    public static final String SURFACE_SAMPLER = "SurfaceSampler";
    /** The blocks' own colors, an entry a column and a face a row ({@link SurfacePalette}). */
    public static final String SURFACE_PALETTE_SAMPLER = "SurfacePaletteSampler";
    /** The lights' visibility volumes, read with linear filtering ({@link VisibilityVolumes}). */
    public static final String VOLUME_SAMPLER = "VolumeSampler";
    /** The texture holding each tile's set of the lights it may find, a texel a word ({@link TiledLights}). */
    public static final String TILE_SAMPLER = "TileSampler";
    /** The images lights shine through, a slot each with its mips ({@link MaskImages}). */
    public static final String MASK_SAMPLER = "MaskSampler";
    /**
     * The define of the programs drawing lights through their masks ({@link DepthGpu.Masked}), which read
     * {@link #MASK_SAMPLER} besides, and of the richer beams' ({@link HazeBlock.Beams}). They are apart as their code
     * costs every frame, masked light or not.
     */
    public static final String MASKS_DEFINE = "MASKS";
    /** The define of the shader for a frame with a light standing in for its block's game light. */
    public static final String STAND_IN_DEFINE = "STAND_IN";
    /**
     * The define, beside {@link #STAND_IN_DEFINE}, of the stand-in shader for a frame in which a light standing in
     * still fades: it crosses the lights standing in faded in whole with the pixel without them, which costs a pixel
     * such a light reaches; any other frame with one standing in is drawn without that code.
     */
    public static final String STAND_IN_FADING_DEFINE = "STAND_IN_FADING";
    /**
     * The define, beside {@link #STAND_IN_DEFINE}, of the stand-in shader working a pixel's surface out again for each
     * light hanging in other light, as the other shaders do, for a frame whose lights may show on one surface apart
     * ({@link LightBlocks#surfacesAlike}), fading or not; any other frame's works it out once a pixel, before its
     * lights, and keeps none of what it is worked out from through them.
     */
    public static final String SURFACE_PER_LIGHT_DEFINE = "SURFACE_PER_LIGHT";
    /**
     * The define of the sky path: the shader for a frame whose game light round the camera holds sky light, which
     * yields to the lights, and with no light standing in, drawing it as the stand-in shader draws a pixel none stands
     * in at, from the first grid alone.
     */
    public static final String SKY_YIELD_DEFINE = "SKY_YIELD";
    /** The define of the shader for the second pass, over translucent geometry drawn since the first. */
    public static final String TRANSLUCENT_DEFINE = "TRANSLUCENT";
    /**
     * The define of the shader reading partial volumes ({@link VisibilityVolumes}): a frame with one
     * drawn is drawn by it, and any other by the shader without that code, which costs every shadowed pixel.
     */
    public static final String PARTIAL_DEFINE = "PARTIAL_VOLUMES";
    /**
     * The define, beside {@link #PARTIAL_DEFINE}, of the shader reading the side shares of cells whose open part wraps
     * their shape ({@link BlockShapes#wraps}): a frame drawing a volume holding one is drawn by it, any other without.
     */
    public static final String WRAPPING_DEFINE = "WRAPPING_VOLUMES";
    /** The define of the pass shading only every spacing-th pixel of every spacing-th row ({@link LightDetail}). */
    public static final String HALF_LIGHT_DEFINE = "HALF_LIGHT";
    /**
     * The define of the pass giving every pixel the light of those kept at half the resolution round it: one for every
     * frame's shader, marking in the depth it writes a pixel none of them lies on the surface of, and the pass over
     * translucents', which shades such a pixel whole itself.
     */
    public static final String HALF_COMPOSITE_DEFINE = "HALF_COMPOSITE";
    /**
     * The define, beside {@link #HALF_COMPOSITE_DEFINE} in the first pass, of the composite letting go the pixels the
     * fill would write as shown on a light's own block: a frame whose table of own blocks holds any is drawn by it
     * ({@link OwnBlocks#composite}), any other without that code.
     */
    public static final String OWN_SKIP_DEFINE = "OWN_SKIP";
    /** What that pass reads the kept pixels from. */
    public static final String HALF_LIGHT_SAMPLER = "HalfLightSampler";
    /**
     * The define of the pass shading whole the pixels that pass marked, drawn apart from it so that pass holds none of
     * the registers a pixel's shading takes.
     */
    public static final String HALF_FILL_DEFINE = "HALF_FILL";
    /** The define of the shader lighting the items in a target of their own, where it holds them whole. */
    public static final String ITEMS_DEFINE = "ITEMS";
    /** The define of the particle shader for particles drawn before the lights' pass, by the frame before's blocks. */
    public static final String BEFORE_LIGHTS_DEFINE = "BEFORE_LIGHTS";
    /** The define of the particle shader for pieces of blocks and items, which piece.fsh draws. */
    public static final String PIECES_DEFINE = "PIECES";
    /** The nearest and the farthest depth of the pixels each texel of the beams' target stands for. */
    public static final String HAZE_DEPTH_SAMPLER = "HazeDepthSampler";
    /** Has the pass putting the beams into the picture dim them by how opaque clear things are. */
    public static final String HAZE_ALPHA_DEFINE = "HAZE_ALPHA";
    /** The copy of the picture whose alpha says that. */
    public static final String PICTURE_SAMPLER = "PictureSampler";
    /** What the pass putting the beams into the picture reads them, added up, from. */
    public static final String HAZE_SAMPLER = "HazeSampler";
    /** The block such particles read the camera by, against the one those blocks were written for. */
    public static final String PARTICLE_CAMERA_BLOCK = "LuminelParticleCamera";
    /** The bytes of that block: a vec4. */
    public static final int PARTICLE_CAMERA_BYTES = 16;
    /** The define giving the shader the room in the lights' block, {@link LightBlocks#MAX_LIGHTS}. */
    public static final String MAX_LIGHTS_DEFINE = "MAX_LIGHTS";

    private ShaderContract() {
    }

    /** The samplers a pipeline names, the stand-in pipeline's the second grid too; the game's lightmaps among them. */
    public static List<String> samplers(boolean standIn) {
        List<String> samplers = new ArrayList<>(List.of(DEPTH_SAMPLER, SCENE_SAMPLER, LIGHTMAP_SAMPLER,
            STEADY_LIGHTMAP_SAMPLER, GAME_LIGHT_SAMPLER, VOLUME_SAMPLER, TILE_SAMPLER, SURFACE_SAMPLER,
            SURFACE_PALETTE_SAMPLER));
        if (standIn) {
            samplers.add(GAME_LIGHT_WITHOUT_SAMPLER);
        }
        return samplers;
    }

    /**
     * The samplers the pass putting together the pixels kept at half resolution reads: the depth, scene and them, and
     * the tiles, for whether any light may reach a pixel; letting go a light's own block's, the surface grid too, for
     * the normal the fill would take.
     */
    public static List<String> compositeSamplers(boolean ownSkip) {
        List<String> samplers = new ArrayList<>(List.of(DEPTH_SAMPLER, SCENE_SAMPLER, HALF_LIGHT_SAMPLER,
            TILE_SAMPLER));
        if (ownSkip) {
            samplers.add(SURFACE_SAMPLER);
        }
        return samplers;
    }

    /** The samplers the pass over translucents reads: no scene nor game light, the depth twice. */
    public static List<String> translucentSamplers() {
        return List.of(DEPTH_SAMPLER, DEPTH_BEFORE_SAMPLER, VOLUME_SAMPLER, TILE_SAMPLER);
    }

    /**
     * The samplers the pass putting together the pixels the pass over translucents kept at half resolution reads: its
     * own, as it shades whole the pixels it cannot give, and them; no scene, as the blend screens their light in.
     */
    public static List<String> translucentCompositeSamplers() {
        List<String> samplers = new ArrayList<>(translucentSamplers());
        samplers.add(HALF_LIGHT_SAMPLER);
        return samplers;
    }

    /** The samplers Luminel's particle shader reads of the pass besides the game's own ({@code ParticleLights}). */
    public static List<String> particleSamplers() {
        return List.of(TILE_SAMPLER, VOLUME_SAMPLER, GAME_LIGHT_SAMPLER, GAME_LIGHT_WITHOUT_SAMPLER);
    }

    /** The samplers Luminel's particle shader declares: the pass's and the steady lightmap. */
    public static List<String> particleShaderSamplers() {
        List<String> samplers = new ArrayList<>(particleSamplers());
        samplers.add(STEADY_LIGHTMAP_SAMPLER);
        return samplers;
    }

    /**
     * The samplers the hand's lightmap is drawn from ({@code HandLight}): the particles' but the tiles, as only the
     * lights round the camera reach the eye, and the game's light grid, as the eye needs only the light without the
     * blocks lights stand in for; and the game's lightmaps.
     */
    public static List<String> handSamplers() {
        return List.of(VOLUME_SAMPLER, GAME_LIGHT_WITHOUT_SAMPLER, LIGHTMAP_SAMPLER, STEADY_LIGHTMAP_SAMPLER);
    }

    /** A uniform block the renderer fills each frame, by the name the shader gives it, with the bytes written. */
    public enum Block {
        /** The frame's: the screen, depth's range, view, tiles and bins ({@link LightBlocks#writeFrame}). */
        FRAME("LuminelFrame", LightBlocks.FRAME_BYTES),
        /** The lights', four vec4s a light ({@link LightBlocks#writeLights}). */
        LIGHTS("LuminelLights", LightBlocks.LIGHTS_BYTES),
        /** The quad the lights are drawn with ({@link TiledLights#writeQuad}). */
        QUAD("LuminelQuad", LightBlocks.QUAD_BYTES),
        /** Each light's entry for its visibility volume ({@link VisibilityVolumes}). */
        SHADOWS("LuminelShadows", VisibilityVolumes.BLOCK_BYTES),
        /** An entry for each light a ship of Sable's may shadow, read only where a version's shader does. */
        SHIP_SHADOWS("LuminelShipShadows", VisibilityVolumes.SHIP_BLOCK_BYTES),
        /** The quads the lights' beams in the air are drawn with, read by their shaders alone ({@link HazeBlock}). */
        HAZE("LuminelHaze", HazeBlock.BYTES);

        /** The blocks of the light shader, and of one that reads no ships' shadows. */
        public static final List<Block> LIGHT_SHADER = List.of(FRAME, LIGHTS, QUAD, SHADOWS, SHIP_SHADOWS);
        public static final List<Block> WITHOUT_SHIPS = List.of(FRAME, LIGHTS, QUAD, SHADOWS);
        /**
         * The blocks the shaders lighting points read, a particle's vertices and the hand's lightmap, where they read
         * no ships' shadows: all but the quad's.
         */
        public static final List<Block> LIT_POINTS = List.of(FRAME, LIGHTS, SHADOWS);
        /** The blocks a beam in the air is drawn from. */
        public static final List<Block> HAZE_BEAMS = List.of(FRAME, LIGHTS, SHADOWS, HAZE);

        private final String shaderName;
        private final int bytes;

        Block(String shaderName, int bytes) {
            this.shaderName = shaderName;
            this.bytes = bytes;
        }

        public String shaderName() {
            return shaderName;
        }

        /** The block's room in bytes, all of which a full frame writes. */
        public int bytes() {
            return bytes;
        }
    }
}
