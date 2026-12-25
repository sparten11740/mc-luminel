#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

// What 1.21.11 and later give the light shader's shared body (luminel:depth_lights.glsl). The pipeline defines
// MAX_LIGHTS, its variant's own, as STAND_IN for a frame with a light standing in and SKY_YIELD for the sky path; on
// 26.3 Stonecutter renames the imports to #include.

// Asks NVIDIA's GL compiler not to unroll the pass's loops, which runs the pass faster there; other drivers ignore it,
// and from 26.3 the SPIR-V compile drops it.
#pragma optionNV(unroll none)

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:light_inputs.glsl>
#moj_import <luminel:depth_lights_inputs.glsl>
#moj_import <luminel:occlusion.glsl>

// The lightmap read between its texels, as the game's terrain shader reads it for a corner of a face; both lightmaps
// are read so, at their one level, needing no derivatives.
vec3 luminelLightmapColor(vec2 levels) {
    return textureLod(LightmapSampler, (levels + 0.5) / float(LUMINEL_LIGHT_LEVELS), 0.0).rgb;
}

vec3 luminelSteadyLightmapColor(vec2 levels) {
    return textureLod(SteadyLightmapSampler, (levels + 0.5) / float(LUMINEL_LIGHT_LEVELS), 0.0).rgb;
}

#moj_import <luminel:game_light_grid.glsl>
#moj_import <luminel:stand_in.glsl>
#moj_import <luminel:game_light.glsl>
#moj_import <minecraft:fog.glsl>

// The game's fog at a place counted from the camera along the world's axes, as its terrain shader works it out: its
// color, and how far it hides the place.
vec4 luminelFog(vec3 fromCamera) {
    return vec4(FogColor.rgb, FogColor.a * total_fog_value(fog_spherical_distance(fromCamera),
        fog_cylindrical_distance(fromCamera), FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart,
        FogRenderDistanceEnd));
}

//? if <26.3 {
flat in mat4 inverseProjection;

out vec4 fragColor;
//?} else {
/*layout(location = 0) flat in mat4 inverseProjection;

layout(location = 0) out vec4 fragColor;
*///?}

#moj_import <luminel:light_blocks.glsl>
#ifdef MASKS
#moj_import <luminel:spot_mask.glsl>
#endif
#moj_import <luminel:depth_lights.glsl>
