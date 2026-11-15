#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:projection.glsl>
#include <luminel:lighting.glsl>

// Lights the world from its depth alone, one full-screen triangle once the level is drawn: each pixel's view-space
// position comes back from its depth and the inverse of the game's own projection, its normal from its neighbours'
// positions, and every light in reach adds to it, by the shared maths of luminel:lighting.glsl. SHAPING and
// MAX_LIGHTS are defined by the pipeline: 0 adds the light's colour, 1 is blended against the scene's colour by the
// pipeline's blend function, 2 reads the scene's colour and keeps only its hue.

layout(std140) uniform LuminelFrame {
    vec2 ScreenSize;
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
#if SHAPING == 2
uniform sampler2D SceneSampler;
#endif

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// The view-space position of a pixel, from its depth; a pixel off the screen takes its nearest edge's.
vec3 viewPosition(ivec2 pixel, mat4 inverseProjection) {
    ivec2 clamped = clamp(pixel, ivec2(0), ivec2(ScreenSize) - 1);
    float depth = texelFetch(DepthSampler, clamped, 0).r;
    return luminelViewPosition((vec2(clamped) + 0.5) / ScreenSize, depth, inverseProjection, DepthZeroToOne != 0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    if (depth == FarDepth) {
        discard;
    }
    mat4 inverseProjection = inverse(ProjMat);
    vec3 position = viewPosition(pixel, inverseProjection);
    vec3 normal = luminelNormal(position, viewPosition(pixel + ivec2(-1, 0), inverseProjection),
        viewPosition(pixel + ivec2(1, 0), inverseProjection), viewPosition(pixel + ivec2(0, -1), inverseProjection),
        viewPosition(pixel + ivec2(0, 1), inverseProjection));

    vec3 light = vec3(0.0);
    for (int i = 0; i < LightCount; i++) {
        light += luminelShade(position, normal, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 2],
            Lights[i * 4 + 3]);
    }

#if SHAPING == 2
    light *= luminelHue(texelFetch(SceneSampler, pixel, 0).rgb);
#endif

    fragColor = vec4(light, 1.0);
}
