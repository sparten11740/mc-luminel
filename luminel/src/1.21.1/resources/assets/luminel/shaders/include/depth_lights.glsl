// The depth renderer's light shader on 1.21.1, imported by one fragment shader for each shaping mode
// (core/depth_lights_<mode>.fsh), each defining SHAPING before it, since 1.21.1's core shaders take no defines from the
// game: 0 adds the light's colour, 1 is blended against the scene's colour by the renderer's blend function, 2 reads
// the scene's colour and keeps only its hue. One screen-filling quad after the opaque world: each pixel's view-space
// position comes back from its depth and the game's projection, inverted here, its normal from its neighbours'
// positions, and every light in reach adds to it, by the shared maths of luminel:lighting.glsl.

#moj_import <luminel:lighting.glsl>

// The room in the lights' uniform block, as LightBlocks.MAX_LIGHTS: the renderer checks the block's size against
// what it writes as the shader loads.
#define MAX_LIGHTS 256

// The game's projection of the level, view bobbing and screen effects included, as its shaders name it.
uniform mat4 ProjMat;

layout(std140) uniform LuminelFrame {
    vec2 ScreenSize;
    int LightCount;
    // 1 when the depth buffer holds clip-space depth as it is (zero-to-one depth), 0 when OpenGL moved it from -1..1.
    int DepthZeroToOne;
    // The depth where nothing was drawn and nothing is lit: 1, or 0 where the game draws depth reversed.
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

out vec4 fragColor;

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
