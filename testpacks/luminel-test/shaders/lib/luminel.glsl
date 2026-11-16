// Luminel's lights in a shader pack: the include of Luminel's shader-pack contract, version 2, as docs/shader-packs.md
// in Luminel's repository describes it (github.com/sparten11740/mc-luminel).
//
// Licence: CC0 1.0 Universal (creativecommons.org/publicdomain/zero/1.0). To the extent possible under law, Luminel's
// authors waive all copyright and related or neighbouring rights to this file, so that any shader pack may copy it
// under whatever licence the pack has. CC0 is the working assumption while the choice of licence for this file is
// still open; Luminel itself is Apache-2.0 or MIT.
//
// A pack names Luminel's texture in its shaders.properties,
//     customTexture.luminelLights = luminel:lights
// includes this file in the programs that light surfaces, and adds Luminel's light to its block light before it
// multiplies by the surface's colour:
//     blockLight += luminelLight(playerPos, worldNormal) * MY_BLOCKLIGHT_SCALE;
// where playerPos is the surface's position relative to the camera in world axes, in blocks, and worldNormal its unit
// normal in world axes. The light is linear RGB with Rec. 709 primaries; 1 is what a white light of intensity 1 gives a
// surface facing it at the light itself, the strength of the game's brightest block light, so a pack scales it by what
// it scales its own block light by at level 15. Without Luminel, Iris binds its missing texture and the light is 0.
//
// It needs GLSL 3.30 or newer (texelFetch, uintBitsToFloat, unsigned integers). The parts between the markers are
// Luminel's own lighting maths, copied from its renderer (assets/luminel/shaders/include/lighting.glsl) by
// tools/include.mjs, so that a light looks the same drawn by a pack as by Luminel: change them there, not here.

uniform sampler2D luminelLights;

// The header's first word, the bytes L, M, N, L, red to alpha; the contract's version this file is written for; and
// the oldest it reads, as the layout only grows (version 1's lights have no cones).
const uint LUMINEL_MAGIC = 0x4C4E4D4Cu;
const uint LUMINEL_CONTRACT = 2u;
const uint LUMINEL_OLDEST_CONTRACT = 1u;
// Texels a row of the texture, each holding one word.
const int LUMINEL_WIDTH = 256;
// Where the header keeps each thing, by word: the version, the light count, where the lights start and the words a
// light takes, where the tiles start, the words a tile takes and the most lights a tile lists, the grid's columns and
// rows, its rectangle of view slopes (least x, least y, most x, most y), and the view (three columns of a rotation,
// then a translation) taking a position relative to the camera into view space.
const int LUMINEL_AT_CONTRACT = 1;
const int LUMINEL_AT_COUNT = 2;
const int LUMINEL_AT_LIGHTS = 3;
const int LUMINEL_AT_LIGHT_WORDS = 4;
const int LUMINEL_AT_TILES = 5;
const int LUMINEL_AT_TILE_WORDS = 6;
const int LUMINEL_AT_TILE_LIGHTS = 7;
const int LUMINEL_AT_COLUMNS = 8;
const int LUMINEL_AT_ROWS = 9;
const int LUMINEL_AT_GRID = 10;
const int LUMINEL_AT_VIEW = 14;
// Where a light keeps each thing, by word from its first: one end, its reach, the other end, its intensity, its colour
// (linear), its fade, the way it faces (zero for a light facing every way), and the cosines of a spot light's outer and
// inner cones' half-angles (LUMINEL_OPEN_CONE for any other light).
const int LUMINEL_LIGHT_FIRST = 0;
const int LUMINEL_LIGHT_REACH = 3;
const int LUMINEL_LIGHT_SECOND = 4;
const int LUMINEL_LIGHT_INTENSITY = 7;
const int LUMINEL_LIGHT_COLOUR = 8;
const int LUMINEL_LIGHT_FADE = 11;
const int LUMINEL_LIGHT_FACING = 12;
const int LUMINEL_LIGHT_OUTER_CONE = 15;
const int LUMINEL_LIGHT_INNER_CONE = 16;
// Lights' numbers a tile packs into each of its words, a byte each.
const int LUMINEL_NUMBERS_A_WORD = 4;
// The most lights luminelLight tests for one pixel, the least ranked of a tile left out beyond it; a pack may define it
// lower before including this file, for its lighter profiles. A tile lists at most 32.
#ifndef LUMINEL_MOST_LIGHTS_A_PIXEL
#define LUMINEL_MOST_LIGHTS_A_PIXEL 32
#endif
// How far in front of the camera a position's slopes are taken at least, in blocks, so that a position at the camera
// or behind it falls in an edge tile rather than dividing by nothing.
const float LUMINEL_NEAREST = 1e-4;

// <shared with luminel.glsl>
// How tightly light gathers about its source beyond the smooth window to its reach, against the square of the distance
// as a share of the reach: 0 leaves only the window; 1 leaves light at 45% of its strength halfway to its reach and 12%
// three quarters of the way. A longer reach spreads the same shape farther, so it lights its middle more strongly too.
const float LUMINEL_DISTANCE_FALLOFF = 1.0;
// How far behind a facing light a surface fades out, in blocks: the wall a strip lies on is lit, the room behind the
// wall is not.
const float LUMINEL_BEHIND_FADE = 0.5;
// How far a facing light shines from off a surface turned its way, in blocks along the surface's normal, scaled by how
// far it turns that way: a floor strip lights its floor, yet a wall or a corner beside it is brightest at the strip.
const float LUMINEL_FACING_LIFT = 0.5;
// How far behind a surface's plane a facing light can lie and still be lifted off it, in blocks: the floor a strip
// lies on is lit, the top of the strip's own housing over it is not.
const float LUMINEL_LIFT_BEHIND = 1.0 / 32.0;
// The cosine of the half-angle a light without a cone is written with for both its cones, a cone open all the way
// round: every light but a spot light, which luminelConeShare then lets through everywhere.
const float LUMINEL_OPEN_CONE = -1.0;
// The least a spot light's cone fades over, as a cosine from its outer cone to its inner: a cone given a hard edge, its
// two angles the same, fades over this sliver rather than dividing by nothing.
const float LUMINEL_CONE_LEAST_FADE = 1e-4;
// </shared with luminel.glsl>

// <shared with luminel.glsl>
// How far along a stretch its point nearest a position lies, from 0 at its start to 1 at its end: toStart the way from
// the position to the start, along the way from the start to the end and lengthSquared that way's length squared; 0
// when the two ends are the same point.
float luminelAlongStretch(vec3 toStart, vec3 along, float lengthSquared) {
    return lengthSquared > 0.0 ? clamp(-dot(toStart, along) / lengthSquared, 0.0, 1.0) : 0.0;
}

// The point of the stretch from start to end nearest a position: start when the two are the same point.
vec3 luminelNearestOnStretch(vec3 position, vec3 start, vec3 end) {
    vec3 along = end - start;
    return start + along * luminelAlongStretch(start - position, along, dot(along, along));
}

// How much of a light reaches a position by the way it faces, toLight the way from the position to the light's
// nearest point: all of it before the light and level with it, fading out over LUMINEL_BEHIND_FADE behind it, and all
// of it for a light facing every way (a zero facing).
float luminelFacingShare(vec3 toLight, vec3 facing) {
    return clamp(1.0 - dot(toLight, facing) / LUMINEL_BEHIND_FADE, 0.0, 1.0);
}

// How much of a light's strength is left at a distance (squared, in blocks) from its nearest point: 1 at the light,
// falling smoothly to 0 at its reach and nothing beyond. With share the distance squared as a share of the reach
// squared, it is (1 - share)^2 / (1 + LUMINEL_DISTANCE_FALLOFF * share), written over one denominator: every light a
// pixel tries works this out, so it divides once.
float luminelFalloff(float distanceSquared, float reach) {
    float reachSquared = reach * reach;
    float left = max(reachSquared - distanceSquared, 0.0);
    return left * left / (reachSquared * (reachSquared + LUMINEL_DISTANCE_FALLOFF * distanceSquared));
}

// How squarely a surface with that normal faces a stretch of light, from 0 to 1, by the ways from the surface to the
// stretch's two ends: the cosine between the normal and the bisector of those two ways. A uniform line of diffuse light
// lights a surface most when the surface turns to that bisector, and by the cosine as it turns away (the closed form of
// its irradiance, Picott's), so a wall square to a strip at its end is lit by the strip running away from it, where the
// strip's nearest point, the end, would only graze the wall. What lies behind the surface is cut off first, as the
// surface cannot see it. Both ends the same, it is the cosine towards that point, as for a point light.
//
// toStart is the way from the surface to the stretch's start, along the way from there to its end and lengthSquared
// that way's length squared. Every light a pixel tries works this out, so it is kept to what the two ways' heights
// over the surface, their lengths squared and their dot product give, without either way's unit vector: with s and e
// the ways (the lower cut off where it meets the surface), their heights h, and p the product of their lengths, the
// cosine squared is (hs^2 e.e + he^2 s.s + 2 hs he p) / (2 p (p + s.e)), two square roots and two divisions a light.
float luminelStretchLambert(vec3 normal, vec3 toStart, vec3 along, float lengthSquared) {
    float startHeight = dot(normal, toStart);
    float endHeight = startHeight + dot(normal, along);
    float startSquared = dot(toStart, toStart);
    float startAlong = dot(toStart, along);
    float endSquared = startSquared + 2.0 * startAlong + lengthSquared;
    float across = startSquared + startAlong;
    bool startLower = startHeight < endHeight;
    float lower = min(startHeight, endHeight);
    float higher = max(startHeight, endHeight);
    float lowerSquared = startLower ? startSquared : endSquared;
    float higherSquared = startLower ? endSquared : startSquared;
    // How far towards the higher end the lower is cut off, and that way's length squared and dot product once it is.
    float cut = lower < 0.0 ? lower / min(lower - higher, -1e-8) : 0.0;
    float cutSquared = max(lowerSquared
        + cut * (2.0 * (across - lowerSquared) + cut * (lowerSquared - 2.0 * across + higherSquared)), 0.0);
    float cutAcross = across + cut * (higherSquared - across);
    lower = max(lower, 0.0);
    float lengths = sqrt(cutSquared * higherSquared);
    float squared = (lower * lower * higherSquared + higher * higher * cutSquared + 2.0 * lower * higher * lengths)
        / max(2.0 * lengths * (lengths + cutAcross), 1e-12);
    return higher > 0.0 ? sqrt(min(squared, 1.0)) : 0.0;
}

// The colour one light adds to a surface at a position with that normal, from the light's four vec4s (one end with its
// reach, the other end, its colour times its intensity and fade, the way it faces), all in one space: view space in
// Luminel's renderer, world axes relative to the camera in a shader pack. Its falloff from the nearest point of its
// stretch, how squarely the surface faces the stretch (luminelStretchLambert, lifted by LUMINEL_FACING_LIFT), and how
// much of it its facing lets through.
// distanceSquared is given the distance from the position to that nearest point, squared, for a shader that goes on
// by it (luminelOnSurface), so the nearest point is found once a light.
vec3 luminelShadeMeasured(vec3 position, vec3 normal, vec4 first, vec4 second, vec4 colour, vec4 facing,
    out float distanceSquared) {
    vec3 toStart = first.xyz - position;
    vec3 along = second.xyz - first.xyz;
    float lengthSquared = dot(along, along);
    vec3 toLight = toStart + along * luminelAlongStretch(toStart, along, lengthSquared);
    distanceSquared = dot(toLight, toLight);
    float liftShare = clamp(1.0 + dot(normal, toLight) / LUMINEL_LIFT_BEHIND, 0.0, 1.0);
    vec3 lift = normal * (LUMINEL_FACING_LIFT * max(dot(normal, facing.xyz), 0.0) * liftShare);
    float lambert = luminelStretchLambert(normal, toStart + lift, along, lengthSquared);
    return colour.rgb
        * (lambert * luminelFalloff(distanceSquared, first.w) * luminelFacingShare(toLight, facing.xyz));
}

// The colour one light adds to a surface, as luminelShadeMeasured gives it, for a shader that needs no distance.
vec3 luminelShade(vec3 position, vec3 normal, vec4 first, vec4 second, vec4 colour, vec4 facing) {
    float distanceSquared;
    return luminelShadeMeasured(position, normal, first, second, colour, facing, distanceSquared);
}

// How much of a light its cone lets through to a position, by the angle between the light's facing (a spot light's
// aim) and the way from the light to the position: all of it within the inner cone, fading smoothly to none at the
// outer, and all of it for a light without a cone. A spot light shines from its first end; the cosines of its cones'
// half-angles are the w of second and of facing.
float luminelConeShare(vec3 position, vec4 first, vec4 second, vec4 facing) {
    if (facing.w <= LUMINEL_OPEN_CONE) {
        return 1.0;
    }
    vec3 away = position - first.xyz;
    float along = dot(away, facing.xyz) * inversesqrt(max(dot(away, away), 1e-8));
    return smoothstep(facing.w, max(second.w, facing.w + LUMINEL_CONE_LEAST_FADE), along);
}
// </shared with luminel.glsl>

// One word of the texture: its texel's four bytes, red the least significant.
uint luminelWord(int index) {
    vec4 texel = texelFetch(luminelLights, ivec2(index % LUMINEL_WIDTH, index / LUMINEL_WIDTH), 0);
    uvec4 bytes = uvec4(texel * 255.0 + 0.5);
    return bytes.r | (bytes.g << 8u) | (bytes.b << 16u) | (bytes.a << 24u);
}

// One word as a count or an index.
int luminelInt(int index) {
    return int(luminelWord(index));
}

// One word as a float, to the bit as Luminel worked it out.
float luminelFloat(int index) {
    return uintBitsToFloat(luminelWord(index));
}

// Three words in a row as a vector.
vec3 luminelVec3(int index) {
    return vec3(luminelFloat(index), luminelFloat(index + 1), luminelFloat(index + 2));
}

// Whether Luminel hands this pack its lights this frame: the texture is Luminel's, of a version this file reads.
// False without Luminel, and while Luminel's own pass draws the lights instead.
bool luminelPresent() {
    return luminelWord(0) == LUMINEL_MAGIC && luminelWord(LUMINEL_AT_CONTRACT) >= LUMINEL_OLDEST_CONTRACT;
}

// How many lights the texture holds this frame, 0 without Luminel.
int luminelLightCount() {
    return luminelPresent() ? luminelInt(LUMINEL_AT_COUNT) : 0;
}

// The tile a position relative to the camera falls in: its slopes in Luminel's view, x and y over the distance in
// front of the camera, placed in the grid's rectangle and held to the grid, the tiles numbered row after row.
int luminelTile(vec3 playerPos) {
    mat3 rotation = mat3(luminelVec3(LUMINEL_AT_VIEW), luminelVec3(LUMINEL_AT_VIEW + 3),
        luminelVec3(LUMINEL_AT_VIEW + 6));
    vec3 view = rotation * playerPos + luminelVec3(LUMINEL_AT_VIEW + 9);
    vec2 slope = view.xy / max(-view.z, LUMINEL_NEAREST);
    vec2 grid = vec2(luminelInt(LUMINEL_AT_COLUMNS), luminelInt(LUMINEL_AT_ROWS));
    vec2 least = vec2(luminelFloat(LUMINEL_AT_GRID), luminelFloat(LUMINEL_AT_GRID + 1));
    vec2 most = vec2(luminelFloat(LUMINEL_AT_GRID + 2), luminelFloat(LUMINEL_AT_GRID + 3));
    ivec2 place = ivec2(clamp(floor((slope - least) / (most - least) * grid), vec2(0.0), grid - 1.0));
    return place.y * int(grid.x) + place.x;
}

// The light one of Luminel's lights, its words starting at word at, gives a surface at a position relative to the
// camera facing that way, both in world axes: nothing beyond its reach or outside its cone, read no further than it
// needs. hasCones says the texture's lights carry their cones, as they do from version 2.
vec3 luminelLightAt(int at, bool hasCones, vec3 playerPos, vec3 worldNormal) {
    vec4 first = vec4(luminelVec3(at + LUMINEL_LIGHT_FIRST), luminelFloat(at + LUMINEL_LIGHT_REACH));
    vec4 second = vec4(luminelVec3(at + LUMINEL_LIGHT_SECOND), LUMINEL_OPEN_CONE);
    vec3 toLight = luminelNearestOnStretch(playerPos, first.xyz, second.xyz) - playerPos;
    if (dot(toLight, toLight) >= first.w * first.w) {
        return vec3(0.0);
    }
    vec4 facing = vec4(luminelVec3(at + LUMINEL_LIGHT_FACING),
        hasCones ? luminelFloat(at + LUMINEL_LIGHT_OUTER_CONE) : LUMINEL_OPEN_CONE);
    if (facing.w > LUMINEL_OPEN_CONE) {
        second.w = luminelFloat(at + LUMINEL_LIGHT_INNER_CONE);
    }
    float cone = luminelConeShare(playerPos, first, second, facing);
    if (cone <= 0.0) {
        return vec3(0.0);
    }
    float strength = luminelFloat(at + LUMINEL_LIGHT_INTENSITY) * luminelFloat(at + LUMINEL_LIGHT_FADE) * cone;
    vec4 colour = vec4(luminelVec3(at + LUMINEL_LIGHT_COLOUR) * strength, 0.0);
    return luminelShade(playerPos, worldNormal, first, second, colour, facing);
}

// The light Luminel's lights give a surface at a position relative to the camera, in world axes and blocks, with that
// unit normal in world axes: linear RGB, the lights listed in the position's tile added together; 0 without Luminel.
vec3 luminelLight(vec3 playerPos, vec3 worldNormal) {
    if (!luminelPresent()) {
        return vec3(0.0);
    }
    int record = luminelInt(LUMINEL_AT_TILES) + luminelTile(playerPos) * luminelInt(LUMINEL_AT_TILE_WORDS);
    int count = min(min(luminelInt(record), luminelInt(LUMINEL_AT_TILE_LIGHTS)), LUMINEL_MOST_LIGHTS_A_PIXEL);
    int lights = luminelInt(LUMINEL_AT_LIGHTS);
    int lightWords = luminelInt(LUMINEL_AT_LIGHT_WORDS);
    bool hasCones = lightWords > LUMINEL_LIGHT_INNER_CONE;
    vec3 light = vec3(0.0);
    uint numbers = 0u;
    for (int listed = 0; listed < count; listed++) {
        if (listed % LUMINEL_NUMBERS_A_WORD == 0) {
            numbers = luminelWord(record + 1 + listed / LUMINEL_NUMBERS_A_WORD);
        }
        light += luminelLightAt(lights + int(numbers & 0xFFu) * lightWords, hasCones, playerPos, worldNormal);
        numbers >>= 8u;
    }
    return light;
}
