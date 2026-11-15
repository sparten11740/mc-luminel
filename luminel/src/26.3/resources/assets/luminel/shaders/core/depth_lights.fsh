#version 330
#extension GL_ARB_separate_shader_objects : require

#include <luminel:lighting.glsl>

// Lights the world from its depth alone, quad by quad over the part of the screen each quad's lights reach, once the
// level is drawn: each pixel's view-space position comes back from its depth and the game's projection, inverted in
// the vertex shader; a pixel none of the quad's lights reaches is let go before anything more is done, and the rest
// take their normal from their neighbours' positions and the quad's lights, from the first in reach on, by the shared
// maths of luminel:lighting.glsl, added to what the quads before put there. SHAPING and MAX_LIGHTS are defined by the
// pipeline: 0 adds the light's colour, 1 multiplies it by the scene's colour, 2 keeps only the scene colour's hue; the
// last two read a copy of the scene.

layout(std140) uniform LuminelFrame {
    vec2 ScreenSize;
    // How many lights the lights' block holds; each quad names its own.
    int LightCount;
    // 1 when the depth buffer holds clip-space depth as it is (Vulkan, and OpenGL with clip control), 0 when OpenGL
    // moved it from -1..1.
    int DepthZeroToOne;
    // The depth where nothing was drawn and nothing is lit: 0, as the game draws depth reversed, near at 1.
    float FarDepth;
};

layout(std140) uniform LuminelLights {
    // Four vec4s a light, packed as luminel:lighting.glsl says.
    vec4 Lights[MAX_LIGHTS * 4];
};

uniform sampler2D DepthSampler;
#if SHAPING != 0
uniform sampler2D SceneSampler;
#endif

layout(location = 0) flat in int firstLight;
layout(location = 1) flat in int lightCount;
layout(location = 2) flat in mat4 inverseProjection;

layout(location = 0) out vec4 fragColor;

// The view-space position of a pixel at that depth.
vec3 viewPosition(ivec2 pixel, float depth) {
    return luminelViewPosition((vec2(pixel) + 0.5) / ScreenSize, depth, inverseProjection, DepthZeroToOne != 0);
}

// The view-space position of a pixel, from its depth; a pixel off the screen takes its nearest edge's.
vec3 viewPosition(ivec2 pixel) {
    ivec2 clamped = clamp(pixel, ivec2(0), ivec2(ScreenSize) - 1);
    return viewPosition(clamped, texelFetch(DepthSampler, clamped, 0).r);
}

// The normal of the surface at a pixel, from its neighbours' positions.
vec3 normalAt(ivec2 pixel, vec3 position) {
    return luminelNormal(position, viewPosition(pixel + ivec2(-1, 0)), viewPosition(pixel + ivec2(1, 0)),
        viewPosition(pixel + ivec2(0, -1)), viewPosition(pixel + ivec2(0, 1)));
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    if (depth == FarDepth) {
        discard;
    }
    vec3 position = viewPosition(pixel, depth);
    int i = firstLight;
    int end = firstLight + lightCount;
    while (i < end && !luminelReaches(position, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 3])) {
        i++;
    }
    if (i == end) {
        discard;
    }
    vec3 normal = normalAt(pixel, position);
    vec3 light = vec3(0.0);
    for (; i < end; i++) {
        light += luminelShade(position, normal, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 2],
            Lights[i * 4 + 3]);
    }

#if SHAPING == 1
    light *= texelFetch(SceneSampler, pixel, 0).rgb;
#elif SHAPING == 2
    light *= luminelHue(texelFetch(SceneSampler, pixel, 0).rgb);
#endif

    fragColor = vec4(light, 1.0);
}
