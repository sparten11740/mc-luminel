// The depth renderer's light shader on 1.21.1, imported by one fragment shader for each shaping mode
// (core/depth_lights_<mode>.fsh), each defining SHAPING before it, since 1.21.1's core shaders take no defines from the
// game. It lights the opaque world from its depth alone, quad by quad over the part of the screen each quad's lights
// reach (core/depth_lights.vsh): each pixel's view-space position comes back from its depth and the game's projection,
// inverted in the vertex shader; a pixel none of the quad's lights reaches is let go before anything more is done, and
// the rest take their normal from their neighbours' positions and the quad's lights, from the first in reach on, by the
// shared maths of luminel:lighting.glsl, blended over what the quads before put there. 0 lights in the light's own
// colour, each light first grown by the share of the headroom the surface had filled, then screened into the headroom
// it has left: the quad's lights into one another here, as the renderer's blend (ONE, ONE_MINUS_SRC_COLOR) screens the
// quad into the scene and the quads before, the same in any order and never past white. 1 adds the light multiplied by
// the scene's colour, 2 in the scene colour's hue, kept to be compared as they are on the other trees. Every mode reads
// the scene from a copy taken before the pass.

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:depth_lights_room.glsl>

// How much each light grows for each share of a channel the surface already showed before any light, for the default
// shaping (luminelHeadroomBoost), as on the other trees: 0 screens light as it is, which left a lone light on the
// moonlit white floor 79% of the red and 56% of the blue that adding gave on 1.21.1; 1 gives
// scene + light * (1 - scene^2), 96% and 81%, with noon pools nearly twice as strong as screened and still unclipped.
// Above 1 a light near its source passes 1 and is held there flat, which from 1.25 clipped the noon floor under a grid
// of 64 lights on 26.3 (not tried here).
const float LUMINEL_HEADROOM_BOOST = 1.0;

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
    vec3 scene = texelFetch(SceneSampler, pixel, 0).rgb;
    vec3 light = vec3(0.0);
    for (; i < end; i++) {
        vec3 one = luminelShade(position, normal, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 2],
            Lights[i * 4 + 3]);
#if SHAPING == 0
        // Grown by what the surface showed, then screened into what the lights before it left, as the blend screens
        // the quad into the scene. No light grows past 1 in a channel, so nothing passes white.
        light += luminelHeadroomBoost(one, scene, LUMINEL_HEADROOM_BOOST) * (1.0 - light);
#else
        light += one;
#endif
    }

#if SHAPING == 1
    light *= scene;
#elif SHAPING == 2
    light *= luminelHue(scene);
#endif

    fragColor = vec4(light, 1.0);
}
