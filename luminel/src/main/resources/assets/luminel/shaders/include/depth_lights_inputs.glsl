// The samplers the depth renderer's light shader reads on every version besides light_inputs.glsl's
// (render.ShaderContract), and the texel readers game_light.glsl uses; imported after light_inputs.glsl.
// luminelLightmapColor and luminelSteadyLightmapColor are each version's own.

// The main target's depth, and its color before any light: read at a pixel's own texel alone, in place behind a
// texture barrier where the version has one, else a copy.
uniform sampler2D DepthSampler;
uniform sampler2D SceneSampler;
#ifdef TRANSLUCENT
// The main target's depth as the first pass found it, before translucent geometry was drawn.
uniform sampler2D DepthBeforeSampler;
#endif
// The color of the game's light at each block and sky light level, and the same without its block light's flicker
// (render.SteadyLightmap).
uniform sampler2D LightmapSampler;
uniform sampler2D SteadyLightmapSampler;

// Each block's entry in the surface palette, laid out as the game light's grid, and the palette: an entry a column, a
// face a row (render.LevelSurfaces, render.SurfacePalette).
uniform sampler2D SurfaceSampler;
uniform sampler2D SurfacePaletteSampler;
// The images lights shine through, a slot each (render.MaskImages), their colors times their alpha, with mips.
#ifdef MASKS
uniform sampler2D MaskSampler;
#endif

vec4 luminelSurfaceGridTexel(ivec2 texel) {
    return texelFetch(SurfaceSampler, texel, 0);
}

vec4 luminelSurfacePaletteTexel(ivec2 texel) {
    return texelFetch(SurfacePaletteSampler, texel, 0);
}

