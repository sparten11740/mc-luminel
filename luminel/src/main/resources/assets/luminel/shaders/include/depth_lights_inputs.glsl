// The samplers the depth renderer's light shader reads on every version besides light_inputs.glsl's
// (render.ShaderContract), and the texel readers game_light.glsl uses; imported after light_inputs.glsl.
// luminelLightmapColour is each version's own.

// The main target's depth, and a copy of its colour before any light.
uniform sampler2D DepthSampler;
uniform sampler2D SceneSampler;
#ifdef TRANSLUCENT
// The main target's depth as the first pass found it, before translucent geometry was drawn.
uniform sampler2D DepthBeforeSampler;
#endif
// The colour of the game's light at each block and sky light level.
uniform sampler2D LightmapSampler;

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
