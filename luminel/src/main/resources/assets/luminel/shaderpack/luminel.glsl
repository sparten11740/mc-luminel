// Luminel's lights in a shader pack: the include of Luminel's shader-pack contract, version 4, described in Luminel's
// docs/shader-packs.md.
//
// License: CC0 1.0 Universal (creativecommons.org/publicdomain/zero/1.0). To the extent possible under law, Luminel's
// authors waive all copyright and related or neighboring rights to this file, so that any shader pack may copy it
// under whatever license the pack has. Luminel itself is Apache-2.0 or MIT.
//
// A pack names Luminel's texture in its shaders.properties,
//     customTexture.luminelLights = luminel:lights
// includes this file where it lights surfaces, and adds Luminel's light to its block light before multiplying by the
// surface's color:
//     blockLight += luminelLight(playerPos, worldNormal) * MY_BLOCKLIGHT_SCALE;
// playerPos is the surface's position relative to the camera in world axes and blocks, worldNormal its unit normal in
// world axes. The result is linear RGB with Rec. 709 primaries. A single white light at full intensity contributes
// up to 0.6 per channel. A light counting as several can give more. Start with the pack's scale for level 15 block
// light. Without Luminel the result is zero. luminelPresent() tells you whether Luminel supplies lights this frame.
// The texture holds at most 256 lights and a tile lists at most 32.
//
// Needs GLSL 3.30 or newer. The marked parts are Luminel's own lighting math, copied from its renderer
// (assets/luminel/shaders/include/lighting.glsl) by tools/include.mjs: change them there, not here.

uniform sampler2D luminelLights;

// The header's first word, the bytes L, M, N, L from red to alpha; the contract version this file is written for; the
// oldest it reads, as the layout only grows; and the first whose lights carry their cones, their second end's color
// and their falloff.
const uint LUMINEL_MAGIC = 0x4C4E4D4Cu;
const uint LUMINEL_CONTRACT = 4u;
const uint LUMINEL_OLDEST_CONTRACT = 1u;
const uint LUMINEL_CONES_CONTRACT = 2u;
const uint LUMINEL_ENDS_CONTRACT = 3u;
const uint LUMINEL_FALLOFF_CONTRACT = 4u;
// Texels a row of the texture, each holding one word.
const int LUMINEL_WIDTH = 256;
// The header's words: the version, the light count, where the lights start and a light's words, where the tiles start,
// a tile's words and the most lights it lists, the grid's columns and rows, its rectangle of view slopes (least x,
// least y, most x, most y), and the view taking a camera-relative position into view space (a rotation's three
// columns, then a translation).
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
// A light's words from its first: one end, its reach, with its falloff in the low bits (luminelFalloff), the other end,
// its intensity, its linear color, its fade, its facing (zero facing every way), the cosines of a spot light's outer
// and inner half-angles (else LUMINEL_OPEN_CONE), and its linear color at the other end, which a segment's may run to
// from the first.
const int LUMINEL_LIGHT_FIRST = 0;
const int LUMINEL_LIGHT_REACH = 3;
const int LUMINEL_LIGHT_SECOND = 4;
const int LUMINEL_LIGHT_INTENSITY = 7;
const int LUMINEL_LIGHT_COLOR = 8;
const int LUMINEL_LIGHT_FADE = 11;
const int LUMINEL_LIGHT_FACING = 12;
const int LUMINEL_LIGHT_OUTER_CONE = 15;
const int LUMINEL_LIGHT_INNER_CONE = 16;
const int LUMINEL_LIGHT_END_COLOR = 17;
// Lights' numbers a tile packs into each of its words, a byte each.
const int LUMINEL_NUMBERS_A_WORD = 4;
// The most lights luminelLight tests a pixel, a tile's least ranked left out beyond it; a pack may define it lower
// before including this file, for its lighter profiles. A tile lists at most 32.
#ifndef LUMINEL_MOST_LIGHTS_A_PIXEL
#define LUMINEL_MOST_LIGHTS_A_PIXEL 32
#endif
// The least distance in front of the camera a position's slopes are taken at, in blocks, so one at or behind the
// camera falls in an edge tile rather than dividing by nothing.
const float LUMINEL_NEAREST = 1e-4;

// <shared with luminel.glsl>
// How tightly a light that sets no gentler falloff (luminelFalloff) gathers about its source within its reach, against
// the distance squared as a share of the reach squared: 0 leaves only the smooth window; 16 leaves 11% of the strength
// halfway to the reach, so a wall takes its nearest light's color rather than every light's in reach alike.
const float LUMINEL_DISTANCE_FALLOFF = 16.0;
// How far behind a facing light a surface fades out, in blocks: the wall a strip lies on is lit, the room behind not.
const float LUMINEL_BEHIND_FADE = 0.5;
// How far a facing light shines from off a surface turned its way, in blocks along the normal, so a wall or corner
// beside a floor strip is brightest at the strip.
const float LUMINEL_FACING_LIFT = 0.5;
// How far behind a surface's plane a facing light may lie and still be lifted off it, in blocks: the floor a strip
// lies on is lit, the top of the strip's own housing is not.
const float LUMINEL_LIFT_BEHIND = 1.0 / 32.0;
// The cone cosine written for a light without a cone: open all the way round.
const float LUMINEL_OPEN_CONE = -1.0;
// The least a spot light's cone fades over, as a cosine, so a hard-edged cone never divides by nothing.
const float LUMINEL_CONE_LEAST_FADE = 1e-4;
// </shared with luminel.glsl>

// <shared with luminel.glsl>
// How far along a stretch its point nearest a position lies, from 0 at its start to 1 at its end; 0 for a point.
// toStart runs from the position to the start, along from the start to the end.
float luminelAlongStretch(vec3 toStart, vec3 along, float lengthSquared) {
    return lengthSquared > 0.0 ? clamp(-dot(toStart, along) / lengthSquared, 0.0, 1.0) : 0.0;
}

// The point of the stretch from start to end nearest a position.
vec3 luminelNearestOnStretch(vec3 position, vec3 start, vec3 end) {
    vec3 along = end - start;
    return start + along * luminelAlongStretch(start - position, along, dot(along, along));
}

// How much of a light its facing lets reach a position, toLight the way to its nearest point: all before it and level
// with it, fading out over LUMINEL_BEHIND_FADE behind it; all for a zero facing.
float luminelFacingShare(vec3 toLight, vec3 facing) {
    return clamp(1.0 - dot(toLight, facing) / LUMINEL_BEHIND_FADE, 0.0, 1.0);
}

// How much of a light's strength is left at a distance squared from its nearest point, 1 at the light to 0 at its
// reach: (1 - s)^2 / (1 + tightness * s), s the distance squared over the reach squared, written over one denominator
// so it divides once. The tightness is LUMINEL_DISTANCE_FALLOFF less the 255ths of it in the reach's low 8 bits.
float luminelFalloff(float distanceSquared, float reach) {
    float tightness = LUMINEL_DISTANCE_FALLOFF
        - float(floatBitsToInt(reach) & 255) * (LUMINEL_DISTANCE_FALLOFF / 255.0);
    float reachSquared = reach * reach;
    float left = max(reachSquared - distanceSquared, 0.0);
    return left * left / (reachSquared * (reachSquared + tightness * distanceSquared));
}

// How squarely a surface faces a stretch of light, 0 to 1: the cosine between the normal and the bisector of the ways
// to the stretch's two ends (Picott's closed form for a uniform line of diffuse light), the part behind the surface
// cut off first, so a wall square to a strip's end is lit by the strip running away from it. For a point, the cosine.
// Without unit vectors: with s and e the ways (the lower cut at the surface), h their heights and p the product of
// their lengths, the cosine squared is (hs^2 e.e + he^2 s.s + 2 hs he p) / (2 p (p + s.e)).
float luminelStretchLambert(vec3 normal, vec3 toStart, vec3 along, float lengthSquared) {
    float startHeight = dot(normal, toStart);
    // A point's closed form is the cosine; a tile's pixels walk the same lights, so this hardly diverges.
    if (lengthSquared <= 0.0) {
        return startHeight > 0.0 ? min(startHeight * inversesqrt(dot(toStart, toStart)), 1.0) : 0.0;
    }
    float endHeight = startHeight + dot(normal, along);
    float startSquared = dot(toStart, toStart);
    float startAlong = dot(toStart, along);
    // Held at 0: by a long stretch's end it may round below, and the root taken of it is NaN, a black pixel.
    float endSquared = max(startSquared + 2.0 * startAlong + lengthSquared, 0.0);
    float across = startSquared + startAlong;
    bool startLower = startHeight < endHeight;
    float lower = min(startHeight, endHeight);
    float higher = max(startHeight, endHeight);
    float lowerSquared = startLower ? startSquared : endSquared;
    float higherSquared = startLower ? endSquared : startSquared;
    // The lower way cut where it meets the surface: how far towards the higher, its length squared and dot product.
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

// The color one light adds to a surface at a position with that normal, from the light's four vec4s, all in one space
// (view space in Luminel's renderer, world axes relative to the camera in a pack): its falloff from its stretch's
// nearest point, times how squarely the surface faces the stretch and how much its facing lets through.
// distanceSquared is given the squared distance to that nearest point, so it is found once a light.
vec3 luminelShadeMeasured(vec3 position, vec3 normal, vec4 first, vec4 second, vec4 color, vec4 facing,
    out float distanceSquared) {
    vec3 toStart = first.xyz - position;
    vec3 along = second.xyz - first.xyz;
    float lengthSquared = dot(along, along);
    vec3 toLight = toStart + along * luminelAlongStretch(toStart, along, lengthSquared);
    distanceSquared = dot(toLight, toLight);
    float liftShare = clamp(1.0 + dot(normal, toLight) / LUMINEL_LIFT_BEHIND, 0.0, 1.0);
    vec3 lift = normal * (LUMINEL_FACING_LIFT * max(dot(normal, facing.xyz), 0.0) * liftShare);
    float lambert = luminelStretchLambert(normal, toStart + lift, along, lengthSquared);
    return color.rgb
        * (lambert * luminelFalloff(distanceSquared, first.w) * luminelFacingShare(toLight, facing.xyz));
}

// luminelShadeMeasured for a shader that needs no distance.
vec3 luminelShade(vec3 position, vec3 normal, vec4 first, vec4 second, vec4 color, vec4 facing) {
    float distanceSquared;
    return luminelShadeMeasured(position, normal, first, second, color, facing, distanceSquared);
}

// How much of a light its cone lets through to a position: all within the inner cone, fading smoothly to none at the
// outer, all for a light without a cone. A spot light shines from its first end; the cosines of its cones' half-angles
// are second.w (inner) and facing.w (outer).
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

// One word as a float, to the bit.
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

// The tile a camera-relative position falls in: its slopes in Luminel's view placed in the grid's rectangle and held
// to the grid, the tiles numbered row after row.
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

// The light one of Luminel's lights, its words from `at`, gives a surface at a camera-relative position facing that
// way, in world axes: nothing beyond its reach or outside its cone, read no further than needed, and only what the
// texture's contract version has. A segment takes the color of its point nearest the position, mixed straight between
// its ends'. Before the version with falloffs a reach's low bits are its own, so luminelFalloff finds them cleared.
vec3 luminelLightAt(int at, uint contract, vec3 playerPos, vec3 worldNormal) {
    uint reach = luminelWord(at + LUMINEL_LIGHT_REACH);
    if (contract < LUMINEL_FALLOFF_CONTRACT) {
        reach &= ~0xFFu;
    }
    vec4 first = vec4(luminelVec3(at + LUMINEL_LIGHT_FIRST), uintBitsToFloat(reach));
    vec4 second = vec4(luminelVec3(at + LUMINEL_LIGHT_SECOND), LUMINEL_OPEN_CONE);
    vec3 toLight = luminelNearestOnStretch(playerPos, first.xyz, second.xyz) - playerPos;
    if (dot(toLight, toLight) >= first.w * first.w) {
        return vec3(0.0);
    }
    vec4 facing = vec4(luminelVec3(at + LUMINEL_LIGHT_FACING),
        contract >= LUMINEL_CONES_CONTRACT ? luminelFloat(at + LUMINEL_LIGHT_OUTER_CONE) : LUMINEL_OPEN_CONE);
    if (facing.w > LUMINEL_OPEN_CONE) {
        second.w = luminelFloat(at + LUMINEL_LIGHT_INNER_CONE);
    }
    float cone = luminelConeShare(playerPos, first, second, facing);
    if (cone <= 0.0) {
        return vec3(0.0);
    }
    float strength = luminelFloat(at + LUMINEL_LIGHT_INTENSITY) * luminelFloat(at + LUMINEL_LIGHT_FADE) * cone;
    vec3 linear = luminelVec3(at + LUMINEL_LIGHT_COLOR);
    vec3 along = second.xyz - first.xyz;
    float lengthSquared = dot(along, along);
    if (contract >= LUMINEL_ENDS_CONTRACT && lengthSquared > 0.0) {
        linear = mix(linear, luminelVec3(at + LUMINEL_LIGHT_END_COLOR),
            luminelAlongStretch(first.xyz - playerPos, along, lengthSquared));
    }
    return luminelShade(playerPos, worldNormal, first, second, vec4(linear * strength, 0.0), facing);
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
    uint contract = luminelWord(LUMINEL_AT_CONTRACT);
    vec3 light = vec3(0.0);
    uint numbers = 0u;
    for (int listed = 0; listed < count; listed++) {
        if (listed % LUMINEL_NUMBERS_A_WORD == 0) {
            numbers = luminelWord(record + 1 + listed / LUMINEL_NUMBERS_A_WORD);
        }
        light += luminelLightAt(lights + int(numbers & 0xFFu) * lightWords, contract, playerPos, worldNormal);
        numbers >>= 8u;
    }
    return light;
}
