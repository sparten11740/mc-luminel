// The depth renderer's light shader on 1.21.1: what this version gives the shared body (luminel:depth_lights.glsl),
// imported by its two fragment shaders (core/depth_lights.fsh, and core/depth_lights_stand_in.fsh, which defines
// STAND_IN first), since 1.21.1's core shaders take no defines from the game.

#moj_import <luminel:depth_lights_room.glsl>
#moj_import <luminel:lighting.glsl>
#moj_import <luminel:depth_lights_inputs.glsl>
#moj_import <luminel:occlusion.glsl>

// The lightmap read between its texels, as 1.21.1's terrain shader reads it for a corner of a face: at a level over
// its texels' count, its first and last texels held at their middles, the game binding it with linear filtering.
vec3 luminelLightmapColour(vec2 levels) {
    float levelCount = float(LUMINEL_LIGHT_LEVELS);
    return texture(LightmapSampler, clamp(levels / levelCount, vec2(0.5 / levelCount), vec2(15.5 / levelCount))).rgb;
}

#moj_import <luminel:game_light.glsl>

flat in mat4 inverseProjection;

out vec4 fragColor;

#moj_import <luminel:depth_lights.glsl>
