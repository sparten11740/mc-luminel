// The samplers the depth renderer's light shader reads on every version (render.ShaderContract), and the texel readers
// occlusion.glsl and game_light.glsl use; imported between lighting.glsl and them. luminelLightmapColour is each
// version's own.

// The main target's depth, and a copy of its colour before any light.
uniform sampler2D DepthSampler;
uniform sampler2D SceneSampler;
#ifdef TRANSLUCENT
// The main target's depth as the first pass found it, before translucent geometry was drawn.
uniform sampler2D DepthBeforeSampler;
#endif
// A texel a tile, then a texel an entry (render.TiledLights).
uniform sampler2D TileSampler;
// The lights' visibility volumes, two slices of cells a texel, filtered linearly (render.VisibilityVolumes).
uniform sampler2D VolumeSampler;
// The colour of the game's light at each block and sky light level.
uniform sampler2D LightmapSampler;
// The game's light round the camera, a byte a block (render.GameLightGrid).
uniform sampler2D GameLightSampler;

// The volumes' texture at a place in texels, filtered between the four texels round it.
vec4 luminelVolumeTexel(vec2 place) {
    return texture(VolumeSampler, place / vec2(textureSize(VolumeSampler, 0)));
}

// A texel of the volumes' texture as it is, where the mask lies in it (render.ShadowMask).
vec4 luminelMaskTexel(ivec2 texel) {
    return texelFetch(VolumeSampler, texel, 0);
}

vec4 luminelGameLightGridTexel(ivec2 texel) {
    return texelFetch(GameLightSampler, texel, 0);
}

// Each block's entry in the surface palette, laid out as the game light's grid, and the palette: an entry a column, a
// face a row (render.LevelSurfaces, render.SurfacePalette).
uniform sampler2D SurfaceSampler;
uniform sampler2D SurfacePaletteSampler;

vec4 luminelSurfaceGridTexel(ivec2 texel) {
    return texelFetch(SurfaceSampler, texel, 0);
}

vec4 luminelSurfacePaletteTexel(ivec2 texel) {
    return texelFetch(SurfacePaletteSampler, texel, 0);
}

#ifdef STAND_IN
#define LUMINEL_STAND_IN
// The game's light round the camera without the blocks lights stand in for, laid out as the grid's texture.
uniform sampler2D GameLightWithoutSampler;

vec4 luminelGameLightWithoutTexel(ivec2 texel) {
    return texelFetch(GameLightWithoutSampler, texel, 0);
}
#endif
