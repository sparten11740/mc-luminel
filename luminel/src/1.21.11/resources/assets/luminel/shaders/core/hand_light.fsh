#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

// Draws the lightmap the first-person hand is drawn by (render.HandLight): a texel for each of the game's lightmap,
// with the lights reaching the eye added (luminel:hand_light.glsl), after the game's vertex shader for a triangle over
// the whole target. The pipeline defines MAX_LIGHTS; on 26.3 Stonecutter renames the imports to #include.

#define LUMINEL_STAND_IN

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:light_inputs.glsl>
#moj_import <luminel:occlusion.glsl>
#moj_import <luminel:game_light_grid.glsl>
#moj_import <luminel:stand_in.glsl>
#moj_import <luminel:light_blocks.glsl>

// The game's lightmap this frame, a texel a block light level across and a sky light level up, and the same without
// its block light's flicker (render.SteadyLightmap).
uniform sampler2D LightmapSampler;
uniform sampler2D SteadyLightmapSampler;

// The game's lightmap at block and sky light levels, as particle_light.glsl reads it; both lightmaps are read so.
vec3 luminelLightmapColour(vec2 levels) {
    return texelFetch(LightmapSampler, ivec2(levels), 0).rgb;
}

vec3 luminelSteadyLightmapColour(vec2 levels) {
    return texelFetch(SteadyLightmapSampler, ivec2(levels), 0).rgb;
}

#moj_import <luminel:particle_light.glsl>
#moj_import <luminel:hand_light.glsl>

//? if <26.3 {
out vec4 fragColor;
//?} else
/*layout(location = 0) out vec4 fragColor;*/

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    fragColor = luminelHandLight(texelFetch(LightmapSampler, texel, 0), texelFetch(SteadyLightmapSampler, texel, 0).rgb,
        float(texel.x));
}
