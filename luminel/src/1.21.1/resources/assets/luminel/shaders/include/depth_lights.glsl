// The depth renderer's light shader on 1.21.1, imported by one fragment shader for each shaping mode
// (core/depth_lights_<mode>.fsh), each defining SHAPING before it, since 1.21.1's core shaders take no defines from the
// game: 0 lights in the light's own colour (taking on some of a strongly coloured surface's colour, read from the
// scene's copy, while the surface term is on), 1 is blended against the scene's colour by the renderer's blend
// function, 2 reads the scene's colour and keeps only its hue. One screen-filling quad after the opaque world: each
// pixel's view-space position comes back from its depth and the game's projection, inverted here, its normal from its
// neighbours' positions, and every light in reach lights it, by the shared maths of luminel:lighting.glsl. In the
// additive mode the lights are screen-blended: each takes its share of the headroom up to white that the scene and the
// others have left, so the shader writes 1 - prod(1 - light) and the renderer blends it with ONE,
// ONE_MINUS_SRC_COLOR, giving 1 - (1 - scene) * prod(1 - light), the same in any order and never past white, as a pass
// drawing each light on its own with that blend would. The scene and hue modes add their lights, as before, kept to
// be compared as they are on the other trees.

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
#if SHAPING == 0 || SHAPING == 2
uniform sampler2D SceneSampler;
#endif
#if SHAPING == 0
// 1 while light on a strongly coloured surface takes on some of its colour (luminelSurface), read from the scene's
// copy; 0 while every light keeps its own colour, and nothing is read from the copy, which is not made then.
uniform int SurfaceColour;
#endif

out vec4 fragColor;

// The view-space position of a pixel, from its depth; a pixel off the screen takes its nearest edge's.
vec3 viewPosition(ivec2 pixel, mat4 inverseProjection) {
    ivec2 clamped = clamp(pixel, ivec2(0), ivec2(ScreenSize) - 1);
    float depth = texelFetch(DepthSampler, clamped, 0).r;
    return luminelViewPosition((vec2(clamped) + 0.5) / ScreenSize, depth, inverseProjection, DepthZeroToOne != 0);
}

#if SHAPING == 0
// The share of each channel's headroom up to white that every light in reach leaves untaken at a surface: each light
// takes its share of what the others have left. No light gives more than 1 in a channel (its colour times intensity
// and fade, falloff, how squarely it faces and the way it faces are each at most 1), so no share goes below 0.
vec3 untakenByLights(vec3 position, vec3 normal) {
    vec3 untaken = vec3(1.0);
    for (int i = 0; i < LightCount; i++) {
        untaken -= untaken * luminelShade(position, normal, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 2],
            Lights[i * 4 + 3]);
    }
    return untaken;
}

// The same with each light multiplied first by what the surface does to it, at most 1 in each channel: a loop of its
// own, so that light the surface term leaves alone is spared a multiplication for every light (8% of the pass at 256
// lights).
vec3 untakenByShapedLights(vec3 position, vec3 normal, vec3 surface) {
    vec3 untaken = vec3(1.0);
    for (int i = 0; i < LightCount; i++) {
        untaken -= untaken * surface * luminelShade(position, normal, Lights[i * 4], Lights[i * 4 + 1],
            Lights[i * 4 + 2], Lights[i * 4 + 3]);
    }
    return untaken;
}

#else
// The light every light in reach adds at a surface, summed.
vec3 addedByLights(vec3 position, vec3 normal) {
    vec3 light = vec3(0.0);
    for (int i = 0; i < LightCount; i++) {
        light += luminelShade(position, normal, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 2],
            Lights[i * 4 + 3]);
    }
    return light;
}
#endif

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

#if SHAPING == 0
    vec3 untaken;
    if (SurfaceColour != 0) {
        untaken = untakenByShapedLights(position, normal, luminelSurface(texelFetch(SceneSampler, pixel, 0).rgb));
    } else {
        untaken = untakenByLights(position, normal);
    }
    fragColor = vec4(1.0 - untaken, 1.0);
#else
    vec3 light = addedByLights(position, normal);
#if SHAPING == 2
    light *= luminelHue(texelFetch(SceneSampler, pixel, 0).rgb);
#endif
    fragColor = vec4(light, 1.0);
#endif
}
