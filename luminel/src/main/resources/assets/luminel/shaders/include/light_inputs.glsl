// The samplers every shader of Luminel's lights reads on every version (render.ShaderContract), and the texel readers
// occlusion.glsl and game_light_grid.glsl use; imported after lighting.glsl and before them.

// Each tile's set of the lights it may find, a texel a word of 32 (render.TiledLights).
uniform sampler2D TileSampler;
// The lights' visibility volumes, two slices of cells a texel, or one cell, filtered linearly
// (render.VisibilityVolumes).
uniform sampler2D VolumeSampler;
// The game's light round the camera, a byte a block (render.GameLightGrid).
uniform sampler2D GameLightSampler;

// The volumes' texture at a place in texels, filtered between the four texels round it; read at its one level,
// because implicit derivatives would hold a quad's lanes together in the light walks.
vec4 luminelVolumeTexel(vec2 place) {
    return textureLod(VolumeSampler, place / vec2(textureSize(VolumeSampler, 0)), 0.0);
}

// A texel of the volumes' texture as it is: a cell of a volume, its reach in a partial one, or the mask
// (render.ShadowMask).
vec4 luminelVolumeTexelAt(ivec2 texel) {
    return texelFetch(VolumeSampler, texel, 0);
}

vec4 luminelGameLightGridTexel(ivec2 texel) {
    return texelFetch(GameLightSampler, texel, 0);
}

// The light shader's stand-in variant, and the particle and hand shaders, which define LUMINEL_STAND_IN themselves,
// read the game's light round the camera without the blocks lights stand in for too, laid out as the grid's texture
// (LUMINEL_LIGHT_WITHOUT). The sky path (SKY_YIELD) reads the game's light by the stand-in math for the sky's part of
// it, from the first grid alone, as no light of its frame stands in.
#ifdef STAND_IN
#define LUMINEL_STAND_IN
#endif
#ifdef LUMINEL_STAND_IN
#define LUMINEL_LIGHT_WITHOUT
#endif
#ifdef SKY_YIELD
#define LUMINEL_STAND_IN
#endif
#ifdef LUMINEL_LIGHT_WITHOUT
uniform sampler2D GameLightWithoutSampler;

vec4 luminelGameLightWithoutTexel(ivec2 texel) {
    return texelFetch(GameLightWithoutSampler, texel, 0);
}
#endif
