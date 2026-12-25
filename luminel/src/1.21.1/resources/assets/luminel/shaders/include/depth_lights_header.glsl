// What 1.21.1 gives the light shader's shared body (luminel:depth_lights.glsl), imported by each of its fragment
// shaders: 1.21.1's core shaders take no defines from the game, so each variant defines its own first, as
// depth_lights_stand_in.fsh defines STAND_IN and depth_lights_sky.fsh SKY_YIELD.

// Asks NVIDIA's GL compiler not to unroll the pass's loops, which runs the pass faster there; other drivers ignore it.
#pragma optionNV(unroll none)

#moj_import <luminel:depth_lights_room.glsl>
#moj_import <luminel:lighting.glsl>
#moj_import <luminel:light_inputs.glsl>
#moj_import <luminel:depth_lights_inputs.glsl>
#moj_import <luminel:occlusion.glsl>

// The lightmap read between its texels as 1.21.1's terrain reads it for a face's corner, its end texels held at their
// middles, both bound with linear filtering; both lightmaps are read so, at their one level, needing no derivatives.
vec2 luminelLightmapPlace(vec2 levels) {
    float levelCount = float(LUMINEL_LIGHT_LEVELS);
    return clamp(levels / levelCount, vec2(0.5 / levelCount), vec2(15.5 / levelCount));
}

vec3 luminelLightmapColor(vec2 levels) {
    return textureLod(LightmapSampler, luminelLightmapPlace(levels), 0.0).rgb;
}

vec3 luminelSteadyLightmapColor(vec2 levels) {
    return textureLod(SteadyLightmapSampler, luminelLightmapPlace(levels), 0.0).rgb;
}

#moj_import <luminel:game_light_grid.glsl>
#moj_import <luminel:stand_in.glsl>
#moj_import <luminel:game_light.glsl>

// The game's fog as it drew the level with it, by the names its shaders take it by.
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform int FogShape;

// The game's fog at a place counted from the camera along the world's axes, as 1.21.1's terrain shader works it out:
// its color, and how far it hides the place.
vec4 luminelFog(vec3 fromCamera) {
    float away = FogShape == 0 ? length(fromCamera) : max(length(fromCamera.xz), abs(fromCamera.y));
    float hidden = away < FogEnd ? smoothstep(FogStart, FogEnd, away) : 1.0;
    return vec4(FogColor.rgb, away <= FogStart ? 0.0 : FogColor.a * hidden);
}

flat in mat4 inverseProjection;

out vec4 fragColor;

#moj_import <luminel:light_blocks.glsl>
#ifdef MASKS
#moj_import <luminel:spot_mask.glsl>
#endif
#moj_import <luminel:depth_lights.glsl>
