#version 330

#moj_import <luminel:lighting.glsl>

// Lights the opaque world from its depth alone, one full-screen triangle after the terrain: each pixel's view-space
// position comes back from its depth, its normal from its neighbours' positions, and every light in reach adds to it,
// by the shared maths of luminel:lighting.glsl. SHAPING and MAX_LIGHTS are defined by the pipeline: 0 adds the light's
// colour, 1 is blended against the scene's colour by the pipeline's blend function, 2 reads the scene's colour and
// keeps only its hue.

layout(std140) uniform LuminelFrame {
    mat4 InvProj;
    vec2 ScreenSize;
    int LightCount;
    float Pad;
};

layout(std140) uniform LuminelLights {
    // Four vec4s a light, packed as luminel:lighting.glsl says.
    vec4 Lights[MAX_LIGHTS * 4];
};

uniform sampler2D DepthSampler;
#if SHAPING == 2
uniform sampler2D SceneSampler;
#endif

in vec2 texCoord;

out vec4 fragColor;

// Depth of the far plane, where nothing was drawn and nothing is lit.
const float SKY_DEPTH = 1.0;

// The view-space position of a pixel, from its depth; a pixel off the screen takes its nearest edge's.
vec3 viewPosition(ivec2 pixel) {
    ivec2 clamped = clamp(pixel, ivec2(0), ivec2(ScreenSize) - 1);
    float depth = texelFetch(DepthSampler, clamped, 0).r;
    return luminelViewPosition((vec2(clamped) + 0.5) / ScreenSize, depth, InvProj, false);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    if (depth >= SKY_DEPTH) {
        discard;
    }
    vec3 position = viewPosition(pixel);
    vec3 normal = luminelNormal(position, viewPosition(pixel + ivec2(-1, 0)), viewPosition(pixel + ivec2(1, 0)),
        viewPosition(pixel + ivec2(0, -1)), viewPosition(pixel + ivec2(0, 1)));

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
