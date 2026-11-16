#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

// The depth renderer's light shader from 1.21.11 on: what these versions give the shared body
// (luminel:depth_lights.glsl). The pipeline defines MAX_LIGHTS and, for a frame with a light standing in, STAND_IN.
// 26.3 imports with #include, a rename Stonecutter makes, and numbers what passes between the shaders.

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:depth_lights_inputs.glsl>
#moj_import <luminel:occlusion.glsl>

// The lightmap read between its texels, as the game's terrain shader reads it for a corner of a face.
vec3 luminelLightmapColour(vec2 levels) {
    return texture(LightmapSampler, (levels + 0.5) / float(LUMINEL_LIGHT_LEVELS)).rgb;
}

#moj_import <luminel:game_light.glsl>

//? if <26.3 {
flat in mat4 inverseProjection;

out vec4 fragColor;
//?} else {
/*layout(location = 0) flat in mat4 inverseProjection;

layout(location = 0) out vec4 fragColor;
*///?}

#moj_import <luminel:depth_lights.glsl>
