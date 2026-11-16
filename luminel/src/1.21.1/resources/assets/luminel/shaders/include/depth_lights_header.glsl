// What 1.21.1 gives the light shader's shared body (luminel:depth_lights.glsl), imported by both its fragment shaders:
// 1.21.1's core shaders take no defines from the game, so depth_lights_stand_in.fsh defines STAND_IN itself first.

#moj_import <luminel:depth_lights_room.glsl>
#moj_import <luminel:lighting.glsl>
#moj_import <luminel:depth_lights_inputs.glsl>
#moj_import <luminel:occlusion.glsl>

// The lightmap read between its texels as 1.21.1's terrain reads it for a face's corner: its end texels held at their
// middles, the game binding it with linear filtering.
vec3 luminelLightmapColour(vec2 levels) {
    float levelCount = float(LUMINEL_LIGHT_LEVELS);
    return texture(LightmapSampler, clamp(levels / levelCount, vec2(0.5 / levelCount), vec2(15.5 / levelCount))).rgb;
}

#moj_import <luminel:game_light.glsl>

flat in mat4 inverseProjection;

out vec4 fragColor;

#moj_import <luminel:depth_lights.glsl>
