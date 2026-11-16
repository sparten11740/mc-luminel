#version 330

// The depth renderer's light shader on 1.21.11, 26.1 and 26.2: what these versions give the shared body
// (luminel:depth_lights.glsl). The pipeline defines MAX_LIGHTS and, for a frame with a light standing in, STAND_IN.

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:depth_lights_inputs.glsl>
#moj_import <luminel:occlusion.glsl>

// The lightmap read between its texels, as the game's terrain shader reads it for a corner of a face.
vec3 luminelLightmapColour(vec2 levels) {
    return texture(LightmapSampler, (levels + 0.5) / float(LUMINEL_LIGHT_LEVELS)).rgb;
}

#moj_import <luminel:game_light.glsl>

flat in mat4 inverseProjection;

out vec4 fragColor;

#moj_import <luminel:depth_lights.glsl>
