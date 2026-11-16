#version 330
#extension GL_ARB_separate_shader_objects : require

// The depth renderer's light shader on 26.3: what this version gives the shared body (luminel:depth_lights.glsl). The
// pipeline defines MAX_LIGHTS and, for a frame with a light standing in, STAND_IN.

#include <luminel:lighting.glsl>
#include <luminel:depth_lights_inputs.glsl>
#include <luminel:occlusion.glsl>

// The lightmap read between its texels, as the game's terrain shader reads it for a corner of a face.
vec3 luminelLightmapColour(vec2 levels) {
    return texture(LightmapSampler, (levels + 0.5) / float(LUMINEL_LIGHT_LEVELS)).rgb;
}

#include <luminel:game_light.glsl>

layout(location = 0) flat in mat4 inverseProjection;

layout(location = 0) out vec4 fragColor;

#include <luminel:depth_lights.glsl>
