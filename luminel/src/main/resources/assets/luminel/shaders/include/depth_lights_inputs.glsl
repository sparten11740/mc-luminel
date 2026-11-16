// What the depth renderer's light shader reads on every version, imported after luminel:lighting.glsl and before
// luminel:occlusion.glsl and luminel:game_light.glsl, whose readers it defines: the samplers, as render.ShaderContract
// names them, and each texture's texel. The lightmap's reader, luminelLightmapColour, is each version's own.

// The main target's depth, and a copy of its colour as the level left it, before any light.
uniform sampler2D DepthSampler;
uniform sampler2D SceneSampler;
// The tiles' texture, a texel a tile and then a texel an entry, read as it is (render.TiledLights).
uniform sampler2D TileSampler;
// The lights' visibility volumes, two slices of cells a texel, read with linear filtering (render.VisibilityVolumes).
uniform sampler2D VolumeSampler;
// The game's lightmap, the colour of its own light at each block and sky light level.
uniform sampler2D LightmapSampler;
// The game's own light round the camera, a byte a block (render.GameLightGrid).
uniform sampler2D GameLightSampler;

// The volumes' texture at a place in texels, filtered between the four texels round it.
vec4 luminelVolumeTexel(vec2 place) {
    return texture(VolumeSampler, place / vec2(textureSize(VolumeSampler, 0)));
}

vec4 luminelGameLightGridTexel(ivec2 texel) {
    return texelFetch(GameLightSampler, texel, 0);
}

#ifdef STAND_IN
#define LUMINEL_STAND_IN
// The game's light round the camera without the blocks lights stand in for, laid out as the grid's texture.
uniform sampler2D GameLightWithoutSampler;

vec4 luminelGameLightWithoutTexel(ivec2 texel) {
    return texelFetch(GameLightWithoutSampler, texel, 0);
}
#endif
