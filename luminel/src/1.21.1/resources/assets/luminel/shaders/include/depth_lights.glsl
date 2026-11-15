// The depth renderer's light shader on 1.21.1, imported by one fragment shader for each shaping mode
// (core/depth_lights_<mode>.fsh), each defining SHAPING before it, since 1.21.1's core shaders take no defines from the
// game. It lights the opaque world from its depth alone, quad by quad over the part of the screen each quad's lights
// reach (core/depth_lights.vsh): each pixel's view-space position comes back from its depth and the game's projection,
// inverted in the vertex shader; a pixel none of the quad's lights reaches (within its reach, and its cone for a spot
// light) is let go before anything more is done, and the rest take their normal from their neighbours' positions and
// the quad's lights, from the first in reach on, by the shared maths of luminel:lighting.glsl, blended over what the
// quads before put there. 0 lights in the light's own colour, each light first taking on the surface's own colour,
// found by taking out of the scene the game's own light on the surface, from the grid of it round the camera through
// the game's lightmap (luminel:game_light.glsl), and grown by the share of the headroom the surface had filled, then
// screened into the headroom it has left: the quad's lights into one another here, as the renderer's blend (ONE,
// ONE_MINUS_SRC_COLOR) screens the quad into the scene and the quads before, the same in any order and never past
// white. 1 adds the light multiplied by the scene's colour, 2 in the scene colour's hue, kept to be compared as they
// are on the other trees. Every mode reads the scene from a copy taken before the pass. A light with shadows is first
// dimmed by the share of it its visibility volume says reaches the pixel past the blocks between, by the shared maths
// of luminel:occlusion.glsl, and, for a light one of Sable's ships may shadow, by the share its ship volume lets past
// the ship's blocks.

// Veil, which Sable carries, reads every core shader of the game's, writes it out again and links it, and looks up each
// uniform the program then has, a uniform block's among them. Three things here are as they are for it. No function is
// declared without its body, which Veil's writer fails on, so luminelVolumeTexel is defined before the import that
// calls it, as are the game light's readers (luminelGameLightGridTexel, luminelLightmapColour). No while loop is used,
// whose body Veil writes out without its semicolons. And every uniform block holds nothing but arrays, of two or more
// ints, floats, their vectors or float matrices: any other member Veil warns of, each entry of an array of structs by
// name, every time the program is linked. So the frame's block, the shadows' and the ships' shadows' are read as rows
// of four ints, in the bytes LightBlocks and VisibilityVolumes write, their floats taken from the ints' bits.
// LightShaders checks every block for this as the shader loads, and the play tests' quiet check reads the log for
// Veil's complaints.

// The lights' visibility volumes, two slices of cells a texel, its texture made with linear filtering by the renderer.
uniform sampler2D VolumeSampler;

// The volumes' texture at a place in texels, filtered between the four texels round it.
vec4 luminelVolumeTexel(vec2 place) {
    return texture(VolumeSampler, place / vec2(textureSize(VolumeSampler, 0)));
}
#define LUMINEL_VOLUME_TEXEL_DEFINED

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:occlusion.glsl>

#if SHAPING == 0
// The game's lightmap, the colour of its own light at each block and sky light level.
uniform sampler2D LightmapSampler;
// The game's own light round the camera, a byte a block (render.GameLightGrid).
uniform sampler2D GameLightSampler;

vec4 luminelGameLightGridTexel(ivec2 texel) {
    return texelFetch(GameLightSampler, texel, 0);
}

// The lightmap read between its texels, as 1.21.1's terrain shader reads it for a corner of a face: at a level over
// its texels' count, its first and last texels held at their middles, the game binding it with linear filtering.
vec3 luminelLightmapColour(vec2 levels) {
    float levelCount = float(LUMINEL_LIGHT_LEVELS);
    return texture(LightmapSampler, clamp(levels / levelCount, vec2(0.5 / levelCount), vec2(15.5 / levelCount))).rgb;
}
#else
vec4 luminelGameLightGridTexel(ivec2 texel) {
    return vec4(0.0);
}

vec3 luminelLightmapColour(vec2 levels) {
    return vec3(1.0);
}
#endif
#define LUMINEL_GAME_LIGHT_READERS_DEFINED

#moj_import <luminel:game_light.glsl>
#moj_import <luminel:depth_lights_room.glsl>

// How many rows of four ints the frame's block holds, a light's entry in the shadows' block, and in the ships'.
#define FRAME_ROWS 8
#define SHADOW_ROWS 3
#define SHIP_SHADOW_ROWS 6

layout(std140) uniform LuminelFrame {
    // Row 0: the screen's size in pixels, two floats; how many lights the lights' block holds (each quad names its
    // own); and 1 when the depth buffer holds clip-space depth as it is (zero-to-one depth), 0 when OpenGL moved it
    // from -1..1. Row 1: the depth where nothing was drawn and nothing is lit, a float: 1, or 0 where the game draws
    // depth reversed. Rows 2 to 5: the columns of the matrix taking view space back to world positions relative to the
    // camera, and row 6 where in its block the camera is, floats, for reading the visibility volumes, whose places are
    // counted from that block, then how the dimension shades a face facing down. Row 7: the camera's block modulo the
    // game light grid's edge, for finding a place's block in the grid, then how the dimension shades a face facing up,
    // floats.
    ivec4 Frame[FRAME_ROWS];
};

layout(std140) uniform LuminelLights {
    // Four vec4s a light, packed as luminel:lighting.glsl says.
    vec4 Lights[MAX_LIGHTS * 4];
};

layout(std140) uniform LuminelShadows {
    // Three rows a light, in the light's place: a LuminelShadow's two vec4s and its ivec4 (render.VisibilityVolumes).
    ivec4 Shadows[MAX_LIGHTS * SHADOW_ROWS];
};

layout(std140) uniform LuminelShipShadows {
    // Six rows for each light a ship may shadow, numbered from 1 in the last int of its entry in the shadows' block: a
    // LuminelShipShadow's five vec4s and its ivec4 (render.VisibilityVolumes).
    ivec4 ShipShadows[MAX_SHIP_SHADOWS * SHIP_SHADOW_ROWS];
};

uniform sampler2D DepthSampler;
uniform sampler2D SceneSampler;
flat in int firstLight;
flat in int lightCount;
flat in mat4 inverseProjection;

out vec4 fragColor;

// The screen's size in pixels, from the frame's block.
vec2 screenSize() {
    return intBitsToFloat(Frame[0].xy);
}

// A light's entry in the shadows' block.
LuminelShadow shadowOf(int light) {
    int row = light * SHADOW_ROWS;
    return LuminelShadow(intBitsToFloat(Shadows[row]), intBitsToFloat(Shadows[row + 1]), Shadows[row + 2]);
}

// A light's entry in the ships' shadows' block, by its number counted from 1.
LuminelShipShadow shipShadowOf(int entry) {
    int row = (entry - 1) * SHIP_SHADOW_ROWS;
    return LuminelShipShadow(intBitsToFloat(ShipShadows[row]), intBitsToFloat(ShipShadows[row + 1]),
        intBitsToFloat(ShipShadows[row + 2]), intBitsToFloat(ShipShadows[row + 3]),
        intBitsToFloat(ShipShadows[row + 4]), ShipShadows[row + 5]);
}

// How much of a light a ship's blocks let reach a pixel, by its ship entry's number counted from 1: all of it for a
// light without one.
float shipVisibility(LuminelVolumePlace at, vec3 lit, int entry) {
    return entry > 0 ? luminelShipVisibility(at, lit, shipShadowOf(entry)) : 1.0;
}

#if SHAPING == 0
// What each light is multiplied by on the pixel's surface (luminelSurface): the game's own light there taken out of
// the scene, from the grid round the camera, or beyond it, or for a quad lit by a light aboard a ship, from where the
// quad's first light hangs, the quad's lights crowding one part of the screen. viewToWorld is the frame's.
vec3 surfaceAt(vec3 scene, vec3 position, vec3 normal, mat4 viewToWorld) {
    vec3 hanging = texelFetch(LightmapSampler, luminelGameLightTexel(Lights[firstLight * 4 + 2]), 0).rgb;
    vec4 cameraFraction = intBitsToFloat(Frame[6]);
    vec4 cameraInGrid = intBitsToFloat(Frame[7]);
    vec3 gridPlace = luminelGridPlace(position + normal * LUMINEL_GAME_LIGHT_LIFT, viewToWorld, cameraFraction.xyz);
    vec4 gameLight = luminelGameLightAt(position, mat3(viewToWorld) * normal, gridPlace, cameraInGrid.xyz, hanging,
        luminelAboardShip(Lights[firstLight * 4 + 2]), vec2(cameraFraction.w, cameraInGrid.w));
    return luminelSurface(scene, gameLight.rgb, gameLight.a);
}
#endif

// The view-space position of a pixel at that depth.
vec3 viewPosition(ivec2 pixel, float depth) {
    return luminelViewPosition((vec2(pixel) + 0.5) / screenSize(), depth, inverseProjection, Frame[0].w != 0);
}

// The view-space position of a pixel, from its depth; a pixel off the screen takes its nearest edge's.
vec3 viewPosition(ivec2 pixel) {
    ivec2 clamped = clamp(pixel, ivec2(0), ivec2(screenSize()) - 1);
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
    if (depth == intBitsToFloat(Frame[1].x)) {
        discard;
    }
    vec3 position = viewPosition(pixel, depth);
    int i = firstLight;
    int end = firstLight + lightCount;
    // A for loop, as Veil writes a while loop's body out without its semicolons.
    for (; i < end; i++) {
        if (luminelReachesInCone(position, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 3])) {
            break;
        }
    }
    if (i == end) {
        discard;
    }
    vec3 normal = normalAt(pixel, position);
    vec3 scene = texelFetch(SceneSampler, pixel, 0).rgb;
    mat4 viewToWorld = mat4(intBitsToFloat(Frame[2]), intBitsToFloat(Frame[3]), intBitsToFloat(Frame[4]),
        intBitsToFloat(Frame[5]));
#if SHAPING == 0
    vec3 surface = surfaceAt(scene, position, normal, viewToWorld);
#endif
    LuminelVolumePlace volumePlace = luminelVolumePlace(position, normal, viewToWorld, intBitsToFloat(Frame[6].xyz));
    vec3 light = vec3(0.0);
    for (; i < end; i++) {
        vec3 one = luminelShadeInCone(position, normal, Lights[i * 4], Lights[i * 4 + 1], Lights[i * 4 + 2],
            Lights[i * 4 + 3]);
        one *= luminelVolumeVisibility(volumePlace, one, shadowOf(i))
            * shipVisibility(volumePlace, one, Shadows[i * SHADOW_ROWS + 2].w);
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
