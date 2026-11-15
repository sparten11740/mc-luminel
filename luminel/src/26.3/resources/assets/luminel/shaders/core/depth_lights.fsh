#version 330
#extension GL_ARB_separate_shader_objects : require

#include <luminel:lighting.glsl>
#include <luminel:occlusion.glsl>
#include <luminel:game_light.glsl>

// Lights the world from its depth alone, quad by quad over the part of the screen each quad's lights reach, once the
// level is drawn: each pixel's view-space position comes back from its depth and the game's projection, inverted in the
// vertex shader; a pixel none of the quad's lights reaches (within its reach, and its cone for a spot light) is let go
// before anything more is done, and the rest take their normal from their neighbours' positions and the quad's lights,
// from the first in reach on, by the shared maths of luminel:lighting.glsl, blended over what the quads before put
// there. SHAPING and MAX_LIGHTS are defined by the pipeline: 0 screens the light's colour into the headroom the surface
// has left, each light first taking on the surface's own colour, found by taking out of the scene the game's own light
// on the surface, from the grid of it round the camera through the game's lightmap (luminel:game_light.glsl), and
// grown by the share the surface had filled, the quad's lights into one another as the pipeline's blend screens the
// quad into the scene; 1 adds it multiplied by the scene's colour, 2 in the scene colour's hue. Every mode reads a copy
// of the scene taken before the pass. A light with shadows is first dimmed by the share of it its visibility volume
// says reaches the pixel past the blocks between, by the shared maths of luminel:occlusion.glsl.

layout(std140) uniform LuminelFrame {
    vec2 ScreenSize;
    // How many lights the lights' block holds; each quad names its own.
    int LightCount;
    // 1 when the depth buffer holds clip-space depth as it is (Vulkan, and OpenGL with clip control), 0 when OpenGL
    // moved it from -1..1.
    int DepthZeroToOne;
    // The depth where nothing was drawn and nothing is lit: 0, as the game draws depth reversed, near at 1.
    float FarDepth;
    // Taking view space back to world positions relative to the camera, and where in its block the camera is, for
    // reading the visibility volumes, whose places are counted from that block.
    mat4 ViewToWorld;
    vec3 CameraFraction;
    // How the dimension shades a face facing down, and (below) facing up: 0.5 and 1 in the overworld.
    float FaceShadeDown;
    // The camera's block modulo the game light grid's edge, for finding a place's block in the grid.
    vec3 CameraInGameLight;
    float FaceShadeUp;
};

layout(std140) uniform LuminelLights {
    // Four vec4s a light, packed as luminel:lighting.glsl says.
    vec4 Lights[MAX_LIGHTS * 4];
};

layout(std140) uniform LuminelShadows {
    // An entry a light, in the light's place (render.VisibilityVolumes).
    LuminelShadow Shadows[MAX_LIGHTS];
};

uniform sampler2D DepthSampler;
uniform sampler2D SceneSampler;
#if SHAPING == 0
// The game's lightmap, the colour of its own light at each block and sky light level.
uniform sampler2D LightmapSampler;
// The game's own light round the camera, a byte a block (render.GameLightGrid).
uniform sampler2D GameLightSampler;
#endif
// The lights' visibility volumes, two slices of cells a texel, read with linear filtering (render.VisibilityVolumes).
uniform sampler2D VolumeSampler;

layout(location = 0) flat in int firstLight;
layout(location = 1) flat in int lightCount;
layout(location = 2) flat in mat4 inverseProjection;

layout(location = 0) out vec4 fragColor;

// The volumes' texture at a place in texels, filtered between the four texels round it.
vec4 luminelVolumeTexel(vec2 place) {
    return texture(VolumeSampler, place / vec2(textureSize(VolumeSampler, 0)));
}

#if SHAPING == 0
vec4 luminelGameLightGridTexel(ivec2 texel) {
    return texelFetch(GameLightSampler, texel, 0);
}

// The lightmap read between its texels, as the game's terrain shader reads it for a corner of a face.
vec3 luminelLightmapColour(vec2 levels) {
    return texture(LightmapSampler, (levels + 0.5) / float(LUMINEL_LIGHT_LEVELS)).rgb;
}

// What each light is multiplied by on the pixel's surface (luminelSurface): the game's own light there taken out of
// the scene, from the grid round the camera, or beyond it, or for a quad lit by a light aboard a ship, from where the
// quad's first light hangs, the quad's lights crowding one part of the screen.
vec3 surfaceAt(vec3 scene, vec3 position, vec3 normal) {
    vec3 hanging = texelFetch(LightmapSampler, luminelGameLightTexel(Lights[firstLight * 4 + 2]), 0).rgb;
    vec3 gridPlace = luminelGridPlace(position + normal * LUMINEL_GAME_LIGHT_LIFT, ViewToWorld, CameraFraction);
    vec4 gameLight = luminelGameLightAt(position, mat3(ViewToWorld) * normal, gridPlace, CameraInGameLight, hanging,
        luminelAboardShip(Lights[firstLight * 4 + 2]), vec2(FaceShadeDown, FaceShadeUp));
    return luminelSurface(scene, gameLight.rgb, gameLight.a);
}
#else
vec4 luminelGameLightGridTexel(ivec2 texel) {
    return vec4(0.0);
}

vec3 luminelLightmapColour(vec2 levels) {
    return vec3(1.0);
}
#endif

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
    while (i < end && !luminelReachesInCone(position, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 3])) {
        i++;
    }
    if (i == end) {
        discard;
    }
    vec3 normal = normalAt(pixel, position);
    vec3 scene = texelFetch(SceneSampler, pixel, 0).rgb;
#if SHAPING == 0
    vec3 surface = surfaceAt(scene, position, normal);
#endif
    LuminelVolumePlace volumePlace = luminelVolumePlace(position, normal, ViewToWorld, CameraFraction);
    vec3 light = vec3(0.0);
    for (; i < end; i++) {
        vec3 one = luminelShadeInCone(position, normal, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 2],
            Lights[i * 4 + 3]);
        one *= luminelVolumeVisibility(volumePlace, one, Shadows[i]);
#if SHAPING == 0
        // Taking on the surface's colour and grown by what it showed, then screened into what the lights before it
        // left, as the blend screens the quad into the scene.
        light += luminelHeadroomBoost(one * surface, scene, LUMINEL_HEADROOM_BOOST) * (1.0 - light);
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
