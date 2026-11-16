// The depth renderer's light shader on 1.21.1, imported by one fragment shader for each shaping mode
// (core/depth_lights_<mode>.fsh), each defining SHAPING before it, since 1.21.1's core shaders take no defines from the
// game. It lights the opaque world from its depth alone, with one quad over the part of the screen the lights reach
// (core/depth_lights.vsh): each pixel's view-space position comes back from its depth and the game's projection,
// inverted in the vertex shader, and tells which lights to try: those reaching round the camera, the first in the
// lights' block, and those its tile lists (luminel:lighting.glsl, render.TiledLights). A pixel none of them reaches
// (within its reach, and its cone for a spot light) is let go before anything more is done, and the rest take their
// normal from their neighbours' positions, once however many lights crowd them, and their lights, from the first in
// reach on, by the shared maths of luminel:lighting.glsl. 0 lights in the light's own colour, each light first taking
// on the surface's own colour, found by taking out of the scene the game's own light on the surface, from the grid of
// it round the camera through the game's lightmap (luminel:game_light.glsl), and grown by the share of the headroom
// the surface had filled, then screened into the headroom it has left: the lights into one another here, as the
// renderer's blend (ONE, ONE_MINUS_SRC_COLOR) screens them into the scene, the same in any order and never past
// white. 1 adds the light multiplied by the scene's colour, 2 in the scene colour's hue, kept to be compared as they
// are on the other trees. Every mode reads the scene from a copy taken before the pass. A light with shadows is first
// dimmed by the share of it its visibility volume says reaches the pixel past the blocks between, by the shared maths
// of luminel:occlusion.glsl, and, for a light one of Sable's ships may shadow, by the share its ship volume lets past
// the ship's blocks; a frame none of whose lights has shadows reads no light's entry.

// Veil, which Sable carries, reads every core shader of the game's, writes it out again and links it, and looks up each
// uniform the program then has, a uniform block's among them. Four things here are as they are for it. No function is
// declared without its body, which Veil's writer fails on, so luminelVolumeTexel is defined before the import that
// calls it, as are the game light's readers (luminelGameLightGridTexel, luminelLightmapColour). No while loop is used,
// whose body Veil writes out without its semicolons, and no function without a value returns early, a bare return
// failing Veil's writer too (addStandIn). And every uniform block holds nothing but arrays, of two or more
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

// STAND_IN is defined by the fragment shader drawn for a frame with a light standing in for its block's own game
// light (Light.standingIn; core/depth_lights_additive_stand_in.fsh), which reads a second grid of the game's light,
// that without such blocks, and is drawn unblended, writing the finished colour (see main). Its reader has its body
// here, before the import that calls it, as Veil asks.
#ifdef STAND_IN
#define LUMINEL_STAND_IN
uniform sampler2D GameLightWithoutSampler;

vec4 luminelGameLightWithoutTexel(ivec2 texel) {
    return texelFetch(GameLightWithoutSampler, texel, 0);
}
#endif

#moj_import <luminel:game_light.glsl>
#moj_import <luminel:depth_lights_room.glsl>

// How many rows of four ints the frame's block holds, a light's entry in the shadows' block, and in the ships'.
#define FRAME_ROWS 11
#define SHADOW_ROWS 3
#define SHIP_SHADOW_ROWS 6

layout(std140) uniform LuminelFrame {
    // Row 0: the screen's size in pixels, two floats; how many lights the lights' block holds; and 1 when the depth
    // buffer holds clip-space depth as it is (zero-to-one depth), 0 when OpenGL moved it from -1..1. Row 1: the depth
    // where nothing was drawn and nothing is lit, a float: 1, or 0 where the game draws depth reversed; then 1 when a
    // light of the frame has shadows, 0 when none has and no entry of the shadows' blocks is read. Rows 2 to 5: the
    // columns of the matrix taking view space back to world positions relative to the camera, and row 6 where in its
    // block the camera is, floats, for reading the visibility volumes, whose places are counted from that block, then
    // how the dimension shades a face facing down. Row 7: the camera's block modulo the game light grid's edge, for
    // finding a place's block in the grid, then how the dimension shades a face facing up, floats. Rows 8 to 10, the
    // tiles a pixel looks its lights up by (render.TiledLights): the rectangle of view slopes the grid is laid over,
    // floats; the rectangle holding every listed light's part of the screen, outside which a pixel looks nothing up,
    // floats; and the grid's columns and rows, how many lights reach round the camera, the first in the lights' block,
    // and the texel of the tiles' texture its entries start at.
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
// The tiles' texture, a texel a tile and then a texel an entry, read as it is (render.TiledLights).
uniform sampler2D TileSampler;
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

// A pixel as its lights are added to it one by one.
struct Lit {
    vec3 position;
    vec3 normal;
    // What the pixel showed before any light.
    vec3 scene;
    LuminelVolumePlace volumePlace;
    // The game's own light on the pixel's surface as the grid round the camera gives it for no light at all, how much
    // the grid counts there and how the game shades the face (luminel:game_light.glsl), read once for the pixel.
    vec4 fromGrid;
    float near;
    float faceShade;
    // The game's light the last light added hung in, as its colour's w packs it (below zero before any), and what
    // light hanging there is multiplied by on this surface (luminelSurface): lights crowding a pixel mostly hang in
    // the same light, so it is worked out again only as that changes.
    float hangsIn;
    vec3 surface;
    // How that surface grows a light near the light's source (luminelNearSource), worked out with it.
    vec2 nearSource;
    // What the lights are screened into: the scene, or, under lights standing in for their blocks' game light, the
    // scene with that light taken out as far as those lights cover the pixel.
    vec3 base;
    // The light added so far.
    vec3 light;
};

#if SHAPING == 0
// Reads the game's own light on a pixel's surface from the grid round the camera, once for the pixel: what each of its
// lights then takes its own from (luminelGameLightUnder), by where it hangs and whether it lies aboard a ship.
// viewToWorld is the frame's.
void readGameLight(inout Lit lit, mat4 viewToWorld) {
    vec3 worldNormal = mat3(viewToWorld) * lit.normal;
    vec3 gridPlace = luminelGridPlace(lit.position + lit.normal * LUMINEL_GAME_LIGHT_LIFT, viewToWorld,
        intBitsToFloat(Frame[6].xyz));
    vec2 faceShades = vec2(intBitsToFloat(Frame[6].w), intBitsToFloat(Frame[7].w));
    lit.fromGrid = luminelGameLightAt(lit.position, worldNormal, gridPlace, intBitsToFloat(Frame[7].xyz), vec3(0.0),
        false, faceShades);
    lit.near = luminelGameLightNear(lit.position);
    lit.faceShade = luminelFaceShade(worldNormal, faceShades.x, faceShades.y);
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

// Whether a light of the lights' block can add anything at a view-space position.
bool reaches(int light, vec3 position) {
    return luminelReachesInCone(position, Lights[light * 4], Lights[light * 4 + 1], Lights[light * 4 + 3]);
}

// The light a tile's entry names, by its place in the lights' block.
int listedLight(int entry) {
    return luminelListedLight(texelFetch(TileSampler, luminelTileTexel(entry), 0));
}

// Adds to a pixel what a light of the lights' block gives it, past its shadow and on the pixel's surface: one, as
// luminelShadeInConeMeasured gave it with distanceSquared, and colour the light's colour vec4.
void screenIn(int light, vec4 colour, vec3 one, float distanceSquared, inout Lit lit) {
    if (Frame[1].y != 0) {
        one *= luminelVolumeVisibility(lit.volumePlace, one, shadowOf(light))
            * shipVisibility(lit.volumePlace, one, Shadows[light * SHADOW_ROWS + 2].w);
    }
#if SHAPING == 0
    if (colour.w != lit.hangsIn) {
        lit.hangsIn = colour.w;
        vec3 hanging = texelFetch(LightmapSampler, luminelGameLightTexel(colour), 0).rgb;
        vec4 gameLight = luminelGameLightUnder(lit.fromGrid, lit.near, lit.faceShade, hanging,
            luminelAboardShip(colour));
        lit.surface = luminelSurface(lit.scene, gameLight.rgb, gameLight.a);
        lit.nearSource = luminelNearSource(lit.surface);
    }
    // Taking on the surface's colour, near its source as far as the surface's brightness lets it, and grown by what
    // the surface showed, then screened into what the lights before it left, as the blend screens them all into the
    // scene. No light grows past 1 in a channel, so nothing passes white.
    vec3 onSurface = luminelOnSurface(one, lit.surface, lit.nearSource, distanceSquared);
    lit.light += luminelHeadroomBoost(onSurface, lit.base, LUMINEL_HEADROOM_BOOST) * (1.0 - lit.light);
#else
    lit.light += one;
#endif
}

// Adds a light of the lights' block to a pixel. A light the pixel takes nothing from, out of its reach or behind the
// surface, is let go there: its shadow is not read and nothing is screened in.
void addLight(int light, inout Lit lit) {
    vec4 colour = Lights[light * 4 + 2];
    float distanceSquared;
    vec3 one = luminelShadeInConeMeasured(lit.position, lit.normal, Lights[light * 4], Lights[light * 4 + 1], colour,
        Lights[light * 4 + 3], distanceSquared);
    if (max(max(one.r, one.g), one.b) > 0.0) {
        screenIn(light, colour, one, distanceSquared, lit);
    }
}

#ifdef STAND_IN
// What the lights standing in for their blocks' game light do at a pixel, summed over them: what they deliver there
// themselves, the colour to recolour the game's light to, each light's hue by how far it reaches the pixel, with
// those weights' sum, and the share of the game's light no light recolours.
struct StandIn {
    vec3 direct;
    vec3 tint;
    float weight;
    float unrecoloured;
};

// Adds a light of the lights' block to the sum if it stands in for its block's game light. It recolours by its
// distance alone, whatever stands between and however the surface faces it, as the game's own light is there all the
// same; what it delivers itself counts its facing, cone and shadow.
void addStandIn(int light, Lit lit, inout StandIn sum) {
    vec4 colour = Lights[light * 4 + 2];
    if (luminelStandsIn(colour)) {
        vec4 first = Lights[light * 4];
        vec4 second = Lights[light * 4 + 1];
        vec3 toLight = luminelNearestOnStretch(lit.position, first.xyz, second.xyz) - lit.position;
        float strength = max(max(colour.r, colour.g), colour.b);
        float reached = min(1.0, LUMINEL_STAND_IN_REACHED * luminelFalloff(dot(toLight, toLight), first.w))
            * min(1.0, LUMINEL_STAND_IN_STRENGTH * strength);
        sum.tint += colour.rgb / max(strength, 1e-4) * reached;
        sum.weight += reached;
        sum.unrecoloured *= 1.0 - reached;
        vec3 one = luminelShadeInCone(lit.position, lit.normal, first, second, colour, Lights[light * 4 + 3]);
        if (Frame[1].y != 0) {
            one *= luminelVolumeVisibility(lit.volumePlace, one, shadowOf(light))
                * shipVisibility(lit.volumePlace, one, Shadows[light * SHADOW_ROWS + 2].w);
        }
        sum.direct += one;
    }
}

// The scene at a pixel as the lights are screened into it, the game's light of the blocks lights stand in for changed
// for those lights (luminelStandInBase): nearby and entry are the first lights to try, as main found them, and
// viewToWorld is the frame's. A pixel no stand-in light reaches reads nothing more and keeps the scene.
vec3 standInBase(Lit lit, int nearby, int roundCamera, int entry, int lastEntry, mat4 viewToWorld) {
    StandIn sum = StandIn(vec3(0.0), vec3(0.0), 0.0, 1.0);
    for (; nearby < roundCamera; nearby++) {
        addStandIn(nearby, lit, sum);
    }
    for (; entry < lastEntry; entry++) {
        addStandIn(listedLight(entry), lit, sum);
    }
    if (sum.weight <= 0.0) {
        return lit.scene;
    }
    vec3 worldNormal = mat3(viewToWorld) * lit.normal;
    vec3 gridPlace = luminelGridPlace(lit.position + lit.normal * LUMINEL_GAME_LIGHT_LIFT, viewToWorld,
        intBitsToFloat(Frame[6].xyz));
    LuminelGameLights gameLight = luminelStandInLight(lit.position, worldNormal, gridPlace,
        intBitsToFloat(Frame[7].xyz));
    float faceShade = luminelFaceShade(worldNormal, intBitsToFloat(Frame[6].w), intBitsToFloat(Frame[7].w));
    return luminelStandInBase(lit.scene, gameLight, faceShade, sum.direct, sum.tint / sum.weight,
        1.0 - sum.unrecoloured);
}
#endif

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    if (depth == intBitsToFloat(Frame[1].x)) {
        discard;
    }
    vec3 position = viewPosition(pixel, depth);
    // The entries the pixel's tile lists, from the first to one before the second: none outside the listed lights.
    ivec2 listed = ivec2(0);
    if (luminelInSlopes(position, intBitsToFloat(Frame[9]))) {
        int tile = luminelTile(position, intBitsToFloat(Frame[8]), Frame[10].xy);
        listed = luminelTileList(texelFetch(TileSampler, luminelTileTexel(tile), 0), Frame[10].w);
    }
    // The first light in reach, among those round the camera and then those listed.
    int roundCamera = Frame[10].z;
    int nearby = 0;
    for (; nearby < roundCamera; nearby++) {
        if (reaches(nearby, position)) {
            break;
        }
    }
    int entry = listed.x;
    if (nearby == roundCamera) {
        for (; entry < listed.y; entry++) {
            if (reaches(listedLight(entry), position)) {
                break;
            }
        }
        if (entry == listed.y) {
            discard;
        }
    }
    Lit lit;
    lit.position = position;
    lit.normal = normalAt(pixel, position);
    lit.scene = texelFetch(SceneSampler, pixel, 0).rgb;
    mat4 viewToWorld = mat4(intBitsToFloat(Frame[2]), intBitsToFloat(Frame[3]), intBitsToFloat(Frame[4]),
        intBitsToFloat(Frame[5]));
    lit.volumePlace = luminelVolumePlace(position, lit.normal, viewToWorld, intBitsToFloat(Frame[6].xyz));
#if SHAPING == 0
    readGameLight(lit, viewToWorld);
#endif
    lit.hangsIn = -1.0;
    lit.surface = vec3(1.0);
    lit.nearSource = vec2(0.0, 1.0);
    lit.light = vec3(0.0);
    lit.base = lit.scene;
#ifdef STAND_IN
    lit.base = standInBase(lit, nearby, roundCamera, entry, listed.y, viewToWorld);
#endif
    for (; nearby < roundCamera; nearby++) {
        addLight(nearby, lit);
    }
    for (; entry < listed.y; entry++) {
        addLight(listedLight(entry), lit);
    }

#if SHAPING == 1
    lit.light *= lit.scene;
#elif SHAPING == 2
    lit.light *= luminelHue(lit.scene);
#endif

#ifdef STAND_IN
    // Unblended: the base with the lights screened into it, as the blend screens them into the scene.
    fragColor = vec4(lit.base + lit.light * (1.0 - lit.base), 1.0);
#else
    fragColor = vec4(lit.light, 1.0);
#endif
}
