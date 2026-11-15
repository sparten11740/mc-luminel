// The depth renderer's light shader on 1.21.1, imported by one fragment shader for each shaping mode
// (core/depth_lights_<mode>.fsh), each defining SHAPING before it, since 1.21.1's core shaders take no defines from the
// game. It lights the opaque world from its depth alone, quad by quad over the part of the screen each quad's lights
// reach (core/depth_lights.vsh): each pixel's view-space position comes back from its depth and the game's projection,
// inverted in the vertex shader; a pixel none of the quad's lights reaches is let go before anything more is done, and
// the rest take their normal from their neighbours' positions and the quad's lights, from the first in reach on, by the
// shared maths of luminel:lighting.glsl, blended over what the quads before put there. 0 lights in the light's own
// colour, each light first taking on some of a coloured surface's own colour, found with the game's lightmap where the
// quad's first light hangs, and grown by the share of the headroom the surface had filled, then screened into the
// headroom it has left: the quad's lights into one another here, as the renderer's blend (ONE, ONE_MINUS_SRC_COLOR)
// screens the quad into the scene and the quads before, the same in any order and never past white. 1 adds the light
// multiplied by the scene's colour, 2 in the scene colour's hue, kept to be compared as they are on the other trees.
// Every mode reads the scene from a copy taken before the pass. A light with shadows is first dimmed by the share of it
// its visibility volume says reaches the pixel past the blocks between, by the shared maths of luminel:occlusion.glsl.

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:occlusion.glsl>
#moj_import <luminel:depth_lights_room.glsl>

layout(std140) uniform LuminelFrame {
    vec2 ScreenSize;
    // How many lights the lights' block holds; each quad names its own.
    int LightCount;
    // 1 when the depth buffer holds clip-space depth as it is (zero-to-one depth), 0 when OpenGL moved it from -1..1.
    int DepthZeroToOne;
    // The depth where nothing was drawn and nothing is lit: 1, or 0 where the game draws depth reversed.
    float FarDepth;
    // Taking view space back to world positions relative to the camera, and where in its block the camera is, for
    // reading the visibility volumes, whose places are counted from that block.
    mat4 ViewToWorld;
    vec3 CameraFraction;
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
#endif
// The lights' visibility volumes, two slices of cells a texel, its texture made with linear filtering by the renderer.
uniform sampler2D VolumeSampler;

flat in int firstLight;
flat in int lightCount;
flat in mat4 inverseProjection;

out vec4 fragColor;

// The volumes' texture at a place in texels, filtered between the four texels round it.
vec4 luminelVolumeTexel(vec2 place) {
    return texture(VolumeSampler, place / vec2(textureSize(VolumeSampler, 0)));
}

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
#if SHAPING == 0
    // The quad's lights crowd one part of the screen, so they are taken to hang in the game's light its first does.
    vec3 surface = luminelSurface(scene,
        texelFetch(LightmapSampler, luminelGameLightTexel(Lights[firstLight * 4 + 2]), 0).rgb);
#endif
    LuminelVolumePlace volumePlace = luminelVolumePlace(position, normal, ViewToWorld, CameraFraction);
    vec3 light = vec3(0.0);
    for (; i < end; i++) {
        vec3 one = luminelShade(position, normal, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 2],
            Lights[i * 4 + 3]);
        one *= luminelVolumeVisibility(volumePlace, one, Shadows[i]);
#if SHAPING == 0
        // Taking on the surface's colour and grown by what it showed, then screened into what the lights before it
        // left, as the blend screens the quad into the scene. No light grows past 1 in a channel, so nothing passes
        // white.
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
