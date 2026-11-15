// The depth renderer's light shader on 1.21.1, imported by one fragment shader for each shaping mode
// (core/depth_lights_<mode>.fsh), each defining SHAPING before it, since 1.21.1's core shaders take no defines from the
// game. It lights the opaque world from its depth alone, quad by quad over the part of the screen each quad's lights
// reach (core/depth_lights.vsh): each pixel's view-space position comes back from its depth and the game's projection,
// inverted in the vertex shader; a pixel none of the quad's lights reaches is let go before anything more is done, and
// the rest take their normal from their neighbours' positions and the quad's lights, from the first in reach on, by the
// shared maths of luminel:lighting.glsl, blended over what the quads before put there. 0 lights in the light's own
// colour, screened into the headroom the surface has left: the quad's lights into one another here, as the renderer's
// blend (ONE, ONE_MINUS_SRC_COLOR) screens the quad into the scene and the quads before, the same in any order and
// never past white; while the surface term is on each light first takes on some of a strongly coloured surface's
// colour. 1 adds the light multiplied by the scene's colour, 2 in the scene colour's hue, kept to be compared as they
// are on the other trees. Every mode reads the scene from its copy, but the first while the surface term is off.

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:depth_lights_room.glsl>

layout(std140) uniform LuminelFrame {
    vec2 ScreenSize;
    // How many lights the lights' block holds; each quad names its own.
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
uniform sampler2D SceneSampler;
#if SHAPING == 0
// 1 while light on a strongly coloured surface takes on some of its colour (luminelSurface), read from the scene's
// copy; 0 while every light keeps its own colour, and nothing is read from the copy, which is not made then.
uniform int SurfaceColour;
#endif

flat in int firstLight;
flat in int lightCount;
flat in mat4 inverseProjection;

out vec4 fragColor;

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

#if SHAPING == 0
// What each light is multiplied by at a pixel, at most 1 in each channel: what the surface does to it while the
// surface term is on, read from the scene's copy, and white, leaving the light as it is, while it is off.
vec3 surfaceAt(ivec2 pixel) {
    return SurfaceColour != 0 ? luminelSurface(texelFetch(SceneSampler, pixel, 0).rgb) : vec3(1.0);
}
#endif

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
#if SHAPING == 0
    vec3 surface = surfaceAt(pixel);
#endif
    vec3 light = vec3(0.0);
    for (; i < end; i++) {
        vec3 one = luminelShade(position, normal, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 2],
            Lights[i * 4 + 3]);
#if SHAPING == 0
        // Screened into what the lights before it left, as the blend screens the quad into the scene. No light gives
        // more than 1 in a channel, so nothing passes white.
        light += surface * one * (1.0 - light);
#else
        light += one;
#endif
    }

#if SHAPING == 1
    light *= texelFetch(SceneSampler, pixel, 0).rgb;
#elif SHAPING == 2
    light *= luminelHue(texelFetch(SceneSampler, pixel, 0).rgb);
#endif

    fragColor = vec4(light, 1.0);
}
