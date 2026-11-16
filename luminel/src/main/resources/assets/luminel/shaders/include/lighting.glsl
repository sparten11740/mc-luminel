// Luminel's lighting maths, the same on every Minecraft version: each version's light shader imports it with
// #moj_import <luminel:lighting.glsl> (#include on 26.3, whose shaders go through shaderc) and keeps only what
// differs between versions (its uniform blocks, how it reads the depth buffer). Everything here works in
// view space, in blocks, and reads no uniform or sampler of its own, so the shader that imports it decides how its
// inputs arrive. The parts between the markers <shared with luminel.glsl> are the shader-pack include's too
// (assets/luminel/shaderpack/luminel.glsl): tools/include.mjs copies them there, and a unit test fails while the two
// differ, so a light drawn by a pack keeps the falloff, nearest point, facing and cone it has here.
//
// A light is packed as four vec4s, the same in every version's uniform block, so that luminelShade can read it whole:
//   [0] xyz one end of the stretch it shines from, w its reach in blocks, measured from the nearest point of it;
//   [1] xyz the other end, the first again for a point light and a spot light; w the cosine of a spot light's inner
//       cone's half-angle, LUMINEL_OPEN_CONE for any other light;
//   [2] rgb its colour times its intensity and fade; w the game's own light where it hangs, its block light times
//       LUMINEL_LIGHT_LEVELS plus its sky light (luminelGameLightTexel), LUMINEL_ABOARD_SHIP more for a light aboard
//       one of Sable's ships, whose blocks the game lights with their plot's light (luminelAboardShip), and
//       LUMINEL_STANDS_IN more for each step of how far one stands in for its block's own game light
//       (luminelStandInShare);
//   [3] xyz the way it faces, of unit length (a spot light's aim), or zero for a light facing every way; w the cosine
//       of a spot light's outer cone's half-angle, LUMINEL_OPEN_CONE for any other light.
//
// Every version's renderer draws its lights with one quad over the part of the screen they reach, its volume two
// vec4s in a block of its own (render.LightBlocks), as the CPU works it out (render.LightVolume, render.TiledLights):
//   [0] the rectangle of view-space slopes the quad covers, x and y over the distance in front of the camera: least
//       x, least y, most x, most y;
//   [1] x how far in front of the camera the rectangle is set up, in blocks; y 1 when the quad covers the whole screen
//       instead, 0 when it does not; z 1 for a quad to draw, 0 for none; w unused.
// A pixel of the quad finds its lights in two places: the lights reaching round the camera, the first in the lights'
// block, which every pixel tests, and the others by its tile, a rectangle of view slopes that lists the lights whose
// part of the screen meets it, in a texture the luminelTile functions below read.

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
// The vertices of the quad over the part of the screen a light reaches: two triangles.
const int LUMINEL_QUAD_VERTICES = 6;
// Where each of those vertices falls on the light's rectangle, from its least corner (0, 0) to its most (1, 1).
const vec2 LUMINEL_QUAD_CORNERS[LUMINEL_QUAD_VERTICES] = vec2[](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(1.0, 1.0),
    vec2(0.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 1.0));
// The quad's depth in normalised device coordinates, between the clip planes whether depth runs from -1 or 0 to 1;
// the quad's depth is neither tested nor written.
const float LUMINEL_QUAD_DEPTH = 0.5;

// The view-space position of a point on screen: screenUv its place, from (0, 0) at the bottom left of the projection's
// clip space to (1, 1) at the top right; depth as the depth buffer holds it, from 0 to 1; inverseProjection the inverse
// of the projection the depth was drawn with. depthZeroToOne says the depth buffer holds clip-space depth as it is
// (Vulkan, or a device in zero-to-one depth); otherwise it holds it moved from -1..1 to 0..1, as OpenGL does.
vec3 luminelViewPosition(vec2 screenUv, float depth, mat4 inverseProjection, bool depthZeroToOne) {
    float clipDepth = depthZeroToOne ? depth : depth * 2.0 - 1.0;
    vec4 view = inverseProjection * vec4(screenUv * 2.0 - 1.0, clipDepth, 1.0);
    return view.xyz / view.w;
}

// The shorter of the two steps from a pixel to its neighbours either side, so that at an edge between near and far
// surfaces the normal is the surface's own, not one spanning the gap.
vec3 luminelShorterStep(vec3 centre, vec3 before, vec3 after) {
    vec3 forward = after - centre;
    vec3 backward = centre - before;
    return dot(forward, forward) < dot(backward, backward) ? forward : backward;
}

// A surface's view-space normal, of unit length and facing the camera, from the view-space positions of a pixel and
// of its four neighbours on screen. Which way the screen's rows run does not matter, as the normal is turned to the
// camera.
vec3 luminelNormal(vec3 centre, vec3 left, vec3 right, vec3 below, vec3 above) {
    vec3 across = luminelShorterStep(centre, left, right);
    vec3 up = luminelShorterStep(centre, below, above);
    vec3 normal = normalize(cross(across, up));
    return dot(normal, centre) > 0.0 ? -normal : normal;
}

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

// The clip-space position of vertex `vertex` (0 to LUMINEL_QUAD_VERTICES - 1) of the quad over the part of the screen
// the lights reach, from the quad's two vec4s as packed above and the projection the scene was drawn with: that
// corner of the rectangle set up at its depth in view space and projected, so that the view bobbing and screen effects
// the projection carries move the quad with the lights; the screen's own corner, for a quad covering it all; or one
// point, leaving no quad at all, for one not to be drawn. Its depth is LUMINEL_QUAD_DEPTH's, as a long segment can set
// the rectangle past the far plane.
vec4 luminelQuadCorner(int vertex, vec4 slopes, vec4 placing, mat4 projection) {
    vec2 corner = LUMINEL_QUAD_CORNERS[vertex];
    if (placing.z < 0.5) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    if (placing.y > 0.5) {
        return vec4(corner * 2.0 - 1.0, LUMINEL_QUAD_DEPTH, 1.0);
    }
    vec4 projected = projection * vec4(mix(slopes.xy, slopes.zw, corner) * placing.x, -placing.x, 1.0);
    return vec4(projected.xy, LUMINEL_QUAD_DEPTH * projected.w, projected.w);
}

// Texels a row of the tiles' texture, which holds a texel for each tile, row after row of the grid, and then the
// entries the tiles list, a light each (render.TiledLights).
const int LUMINEL_TILE_ROW = 256;

// The texel of the tiles' texture numbered `at`, counting along its rows.
ivec2 luminelTileTexel(int at) {
    return ivec2(at % LUMINEL_TILE_ROW, at / LUMINEL_TILE_ROW);
}

// Whether a view-space position lies within a rectangle of view slopes (least x, least y, most x, most y), as the
// one holding every listed light's part of the screen is given: a pixel outside it looks no tile up.
bool luminelInSlopes(vec3 position, vec4 slopes) {
    vec2 slope = position.xy / -position.z;
    return all(greaterThanEqual(slope, slopes.xy)) && all(lessThanEqual(slope, slopes.zw));
}

// The number of the tile a view-space position falls in, counting along the grid's rows: grid is the rectangle of
// view slopes the tiles are laid over, and size how many columns and rows they make. A position past the grid's edge
// falls in the edge's tile, which lists the lights reaching past it.
int luminelTile(vec3 position, vec4 grid, ivec2 size) {
    vec2 slope = position.xy / -position.z;
    ivec2 tile = clamp(ivec2(floor((slope - grid.xy) / (grid.zw - grid.xy) * vec2(size))), ivec2(0), size - 1);
    return tile.y * size.x + tile.x;
}

// The entries a tile lists, from its texel: x the first's number among the texture's texels, y one past the last's.
// The texel holds where the list starts among the entries, red the low byte and green the high, and how many lights
// it lists, blue the low byte and alpha the high; entriesAt is the texel the entries start at.
ivec2 luminelTileList(vec4 texel, int entriesAt) {
    ivec4 bytes = ivec4(texel * 255.0 + 0.5);
    int first = entriesAt + bytes.r + bytes.g * 256;
    return ivec2(first, first + bytes.b + bytes.a * 256);
}

// The light an entry names, by its place in the lights' block, from the entry's texel.
int luminelListedLight(vec4 texel) {
    return int(texel.r * 255.0 + 0.5);
}

// Whether a light can add anything at a view-space position: within its reach of the nearest point of its stretch,
// and not wholly behind the way it faces. A shader drawing a quad's lights lets a pixel go that no light of the quad
// reaches before it rebuilds the pixel's normal, the costly part of lighting it.
bool luminelReaches(vec3 position, vec4 first, vec4 second, vec4 facing) {
    vec3 toLight = luminelNearestOnStretch(position, first.xyz, second.xyz) - position;
    return dot(toLight, toLight) < first.w * first.w && luminelFacingShare(toLight, facing.xyz) > 0.0;
}

// Whether a light can add anything at a position, as luminelReaches says, and within its cone: a pixel outside the
// cones of all the spot lights it tries is let go before its normal is rebuilt.
bool luminelReachesInCone(vec3 position, vec4 first, vec4 second, vec4 facing) {
    return luminelReaches(position, first, second, facing) && luminelConeShare(position, first, second, facing) > 0.0;
}

// Whether a light standing in for its blocks' game light can change anything at a position: within its reach and its
// cone, whichever way it faces, as it recolours that light behind it too.
bool luminelStandInReaches(vec3 position, vec4 first, vec4 second, vec4 facing) {
    vec3 toLight = luminelNearestOnStretch(position, first.xyz, second.xyz) - position;
    return dot(toLight, toLight) < first.w * first.w && luminelConeShare(position, first, second, facing) > 0.0;
}

// The colour one light adds to a surface, as luminelShadeMeasured gives it, times what its cone lets through, giving
// distanceSquared the distance from the position to the nearest point of the light's stretch, squared.
vec3 luminelShadeInConeMeasured(vec3 position, vec3 normal, vec4 first, vec4 second, vec4 colour, vec4 facing,
    out float distanceSquared) {
    return luminelShadeMeasured(position, normal, first, second, colour, facing, distanceSquared)
        * luminelConeShare(position, first, second, facing);
}

// How much each light grows for each share of a channel the surface already showed before any light
// (luminelHeadroomBoost), on every tree: 0 screens light as it is, which left a lone light on the moonlit white
// floor about 80% of the red and 50 to 56% of the blue that adding gave; 1 gives scene + light * (1 - scene^2), 96 to
// 97% and 77 to 81%, with noon pools twice as strong as screened and still unclipped. Above 1 a light near its source
// passes 1 and is held there flat: 1.25 clipped the noon floor under a grid of 64 lights on 26.3.
const float LUMINEL_HEADROOM_BOOST = 1.0;

// One light's colour grown, channel by channel, by how much of that channel the surface already showed before any light
// fell on it, for light screened into the scene: scene is the colour on screen then, from a copy taken before the pass,
// and boost how much the light grows for all of a channel filled. Screened, a light fills only the headroom
// (1 - scene) a surface has left, so on a mid-grey surface it loses much of the strength it would have added; grown by
// (1 + boost * scene) a lone light gives scene + light * (1 + boost * scene) * (1 - scene), which with boost 1 is
// scene + light * (1 - scene^2). It is held to 1, so screened lights still meet in any order and never pass white, and
// every light of a pixel is grown by the same scene, whichever quad draws it.
vec3 luminelHeadroomBoost(vec3 light, vec3 scene, float boost) {
    return clamp(light * (1.0 + boost * scene), 0.0, 1.0);
}

// The game's light levels, 0 to 15, which are also the texels of its lightmap along each axis.
const int LUMINEL_LIGHT_LEVELS = 16;
// What a light aboard one of Sable's ships adds to its lightmap texel in its colour's w, past every texel's number.
const int LUMINEL_ABOARD_SHIP = LUMINEL_LIGHT_LEVELS * LUMINEL_LIGHT_LEVELS;
// How bright the game's own light must be on a surface, in its brightest channel, before light on it takes on any of
// the surface's own colour (luminelSurface), and how bright before it takes on all of it: dimmer, the 8-bit picture
// holds too few steps of even a white surface to be divided by, and the surface is unknown. The game's darkest room
// reads 0.037 at the lowest brightness setting, 0.093 at the default and 0.15 at the highest, so only light the game
// dims further still, as under the Darkness effect, falls below.
const float LUMINEL_SURFACE_DIM = 0.015;
const float LUMINEL_SURFACE_LIT = 0.03;
// What a light is multiplied by on a surface unknown: a mid grey's share of white, about stone's.
const float LUMINEL_SURFACE_UNKNOWN = 0.4;
// How bright the game's own light must be on a surface, in its brightest channel, before the surface's hue counts,
// and how bright before it counts fully: dimmer, the game shows too little of a colour for a light to lose its own
// to it, and the light takes on only how dark the surface is. Block light of level 7 and less reads below.
const float LUMINEL_HUE_DIM = 0.2;
const float LUMINEL_HUE_LIT = 0.35;
// The brightest channel of a surface's own colour that counts as white, which takes a light whole: white concrete's
// (0.81, 0.83, 0.84 on its face); a darker surface takes its own colour's share of each channel, a whiter one no more
// than all.
const float LUMINEL_SURFACE_WHITE = 0.84;
// How bright a pixel on screen must be, in its brightest channel, before its hue counts at all, and how bright before
// it counts fully: darker, the 8-bit picture keeps too little of its hue to go by (black concrete by moonlight reads
// 2 3 7), so light on it takes on only how dark the surface is, not its hue.
const float LUMINEL_SURFACE_UNSEEN = 0.04;
const float LUMINEL_SURFACE_SEEN = 0.08;
// The least the game's light is taken to give in a channel, one step of an 8-bit lightmap, so that a channel the
// lightmap leaves at 0 never divides by 0.
const float LUMINEL_SURFACE_LEAST_LIGHT = 1.0 / 255.0;
// How much more of a light a surface shows right by the light's source than its own colour lets it, for all of white
// the surface's own colour reaches (luminelOnSurface): 6 lets grey concrete (0.29 of white) show a red strip lying on
// it 2.7 times as strongly at the strip, nearly as a white wall does, and black wool (0.1) 1.6 times, so it stays
// dark. A real light's strength climbs steeply as its source nears, where a light's falloff here stays flat within a
// block or two of it, so a dark surface by a light never showed the light's colour strongly.
const float LUMINEL_NEAR_SOURCE_GAIN = 6.0;
// How far from the nearest point of a light's stretch that gain reaches, in blocks: it falls with the square of the
// distance as a share of this, to 37% a block from the light and 2% two blocks from it, so a light hung over a floor
// at the height of a lamp gains next to nothing there.
const float LUMINEL_NEAR_SOURCE_REACH = 1.0;

// The texel of the game's lightmap that gives the colour of the game's own light where a light hangs, from the light's
// colour vec4 as packed above: across, the block light there, and up, the sky light, as the game's own shaders read the
// lightmap. Beyond the grid of the game's light round the camera (luminel:game_light.glsl) a surface is taken to lie
// in the light the light shading it hangs in.
ivec2 luminelGameLightTexel(vec4 colour) {
    int levels = int(colour.w + 0.5) % LUMINEL_ABOARD_SHIP;
    return ivec2(levels / LUMINEL_LIGHT_LEVELS, levels - levels / LUMINEL_LIGHT_LEVELS * LUMINEL_LIGHT_LEVELS);
}

// Whether a light lies aboard one of Sable's ships, from its colour vec4 as packed above: the game lights the ship's
// blocks with their plot's light, which the grid of the game's light round the camera does not hold.
bool luminelAboardShip(vec4 colour) {
    return int(colour.w + 0.5) / LUMINEL_ABOARD_SHIP % 2 == 1;
}

// What a light standing in for its block's own game light (Light.standingIn) adds to its colour's w, past a ship's
// mark, for each of LUMINEL_STAND_IN_STEPS of how far it stands in, which is how far it has taken over its blocks'
// game light times its fade (render.LightBlocks); whether a light stands in at all, and how far, from 0 to 1: the
// shader of a tree that draws stand-ins takes that block's game light out of the picture where such a light falls, as
// far as it stands in (luminelStandInBase in luminel:game_light.glsl).
const int LUMINEL_STANDS_IN = 2 * LUMINEL_ABOARD_SHIP;
const float LUMINEL_STAND_IN_STEPS = 255.0;

bool luminelStandsIn(vec4 colour) {
    return colour.w > float(LUMINEL_STANDS_IN) - 0.5;
}

float luminelStandInShare(vec4 colour) {
    return float(int(colour.w + 0.5) / LUMINEL_STANDS_IN) / LUMINEL_STAND_IN_STEPS;
}

// What each light is multiplied by on a surface showing scene on screen before any light, so that light takes on the
// surface's own colour, as real light does, and as every renderer that knows a surface's colour multiplies by it: a
// white light on black wool leaves it dark, on bricks shows their mortar, and rainbow light over grass leaves it green.
// gameLight is the colour of the game's own light on the surface and shading how the game shaded the surface for its
// facing and its corners (luminelGameLightAt); the game draws a surface as its own colour times both, so the scene over
// them is the surface's own colour, and moonlight's lavender or a torch's orange no longer passes for the colour of a
// white floor. The own colour is taken against white (LUMINEL_SURFACE_WHITE), so a white surface takes a light whole;
// a pixel too dark on screen for its hue to be trusted gives only its brightness, and so does every pixel in dim game
// light (LUMINEL_HUE_DIM): a dark room's walls keep their texture under a light, as dark as they are, and the light
// its own colour. Only where the game's light is too dim for the picture to hold the surface at all
// (LUMINEL_SURFACE_DIM) is the surface taken for a mid grey (LUMINEL_SURFACE_UNKNOWN).
vec3 luminelSurface(vec3 scene, vec3 gameLight, float shading) {
    float light = max(max(gameLight.r, gameLight.g), gameLight.b);
    float lit = smoothstep(LUMINEL_SURFACE_DIM, LUMINEL_SURFACE_LIT, light);
    float seen = smoothstep(LUMINEL_SURFACE_UNSEEN, LUMINEL_SURFACE_SEEN, max(max(scene.r, scene.g), scene.b))
        * smoothstep(LUMINEL_HUE_DIM, LUMINEL_HUE_LIT, light);
    vec3 own = scene / max(gameLight * shading, vec3(LUMINEL_SURFACE_LEAST_LIGHT));
    float brightest = max(max(own.r, own.g), own.b);
    vec3 known = mix(vec3(brightest), own, seen) / max(brightest, LUMINEL_SURFACE_WHITE);
    return mix(vec3(LUMINEL_SURFACE_UNKNOWN), known, lit);
}

// How a surface grows a light near the light's source, worked out once for the surface however many lights fall on it
// (luminelOnSurface): x how much more of a light the surface shows right at the light's source,
// LUMINEL_NEAR_SOURCE_GAIN times the share of white the surface's own colour reaches, and 0 for a surface showing a
// light whole, which no nearness can grow; y the most a light grows there, to what a white surface shows.
vec2 luminelNearSource(vec3 surface) {
    float brightest = max(max(surface.r, surface.g), surface.b);
    float gain = brightest < 1.0 ? LUMINEL_NEAR_SOURCE_GAIN * brightest : 0.0;
    return vec2(gain, 1.0 / max(brightest, 1e-4));
}

// The colour one light shows on a surface: light as luminelShadeMeasured gives it, with the distance squared to the
// nearest point of its stretch that gave too, multiplied by what luminelSurface gives for the surface, and grown near
// the light's source by nearSource, luminelNearSource of that surface. Within about a block of the stretch it shines
// from, the surface shows more of the light than its own colour lets it, by LUMINEL_NEAR_SOURCE_GAIN times the share
// of white the surface reaches, never more than a white surface shows: so an LED strip on grey concrete, deepslate or
// dark oak lights the wall by it in its colour, while black wool stays dark, a white surface shows the light as it
// did, and so does any surface where luminelSurface leaves the light its own colour. The surface's hue is kept, as the
// whole surface colour grows alike.
vec3 luminelOnSurface(vec3 light, vec3 surface, vec2 nearSource, float distanceSquared) {
    float gain = nearSource.y;
    if (nearSource.x > 0.0) {
        float near = exp(-distanceSquared / (LUMINEL_NEAR_SOURCE_REACH * LUMINEL_NEAR_SOURCE_REACH));
        gain = min(1.0 + nearSource.x * near, nearSource.y);
    }
    return light * surface * gain;
}
