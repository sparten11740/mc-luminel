// Luminel's lighting math, the same on every Minecraft version, in view space and blocks, reading no uniform or
// sampler of its own: each version's light shader imports it and keeps only its uniform blocks and depth reads. The
// parts between the <shared with luminel.glsl> markers are copied into the shader-pack include by tools/include.mjs,
// so a pack's lights keep the falloff, nearest point, facing and cone they have here.
//
// A light is four vec4s in every version's uniform block:
//   [0] xyz one end of its stretch; w its reach in blocks from the stretch's nearest point, its falloff in the low
//       bits (luminelFalloff);
//   [1] xyz the other end (the first again for a point or spot light); w the cosine of a spot light's inner
//       half-angle, else LUMINEL_OPEN_CONE, but for a segment whose color runs from one end to the other its other
//       end's color (luminelColorAlong);
//   [2] rgb color (such a segment's brighter end's) times intensity and fade; w the game's light where it hangs,
//       block light * LUMINEL_LIGHT_LEVELS + sky light, plus LUMINEL_ABOARD_SHIP aboard a Sable ship, plus
//       LUMINEL_STANDS_IN for each step it stands in;
//   [3] xyz its unit facing (a spot light's aim), zero facing every way; w the cosine of a spot light's outer
//       half-angle, else LUMINEL_OPEN_CONE.
// The quad the lights are drawn with is two vec4s in a block of its own (render.LightVolume, render.TiledLights):
//   [0] the rectangle of view slopes it covers, x and y over the distance in front: least x, least y, most x, most y;
//   [1] x the distance it is set up at, in blocks; y 1 to cover the whole screen; z 1 to draw it; w unused.
// A pixel tries the lights reaching round the camera, first in the lights' block, and those its tile lists, each of
// them only where its depth's bin holds it too (light_blocks.glsl).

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
// The quad's vertices: two triangles.
const int LUMINEL_QUAD_VERTICES = 6;
// Each vertex's corner of the light's rectangle, from (0, 0) to (1, 1).
const vec2 LUMINEL_QUAD_CORNERS[LUMINEL_QUAD_VERTICES] = vec2[](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(1.0, 1.0),
    vec2(0.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 1.0));
#ifdef STAND_IN
#ifndef SURFACE_PER_LIGHT
// The once variant, which draws a frame split by distance near the camera.
#define LUMINEL_SPLIT_NEAR
#endif
#endif

// Both depths lie inside the clip range whether depth starts at -1 or 0. Only a split pass needs their order:
// its once variant marks near pixels, then the per-light quad passes only where no mark was written. Elsewhere
// depth is ignored or tested against the fill marks at 0 and 1, which either depth meets alike.
const float LUMINEL_QUAD_DEPTH = 0.5;
const float LUMINEL_QUAD_NEAR_DEPTH = 0.25;

// The view-space position of a point on screen: screenUv from (0, 0) bottom left to (1, 1) top right, depth as the
// depth buffer holds it; depthZeroToOne when that is clip-space depth as it is (Vulkan), else OpenGL's moved to 0..1.
vec3 luminelViewPosition(vec2 screenUv, float depth, mat4 inverseProjection, bool depthZeroToOne) {
    float clipDepth = depthZeroToOne ? depth : depth * 2.0 - 1.0;
    vec4 view = inverseProjection * vec4(screenUv * 2.0 - 1.0, clipDepth, 1.0);
    return view.xyz / view.w;
}

// The shorter of the steps to a pixel's neighbors either side, so a normal at an edge between near and far surfaces
// is the surface's own.
vec3 luminelShorterStep(vec3 center, vec3 before, vec3 after) {
    vec3 forward = after - center;
    vec3 backward = center - before;
    return dot(forward, forward) < dot(backward, backward) ? forward : backward;
}

// The most a plane's depths at three pixels in a row miss a straight line by where it does not slope, in a 24-bit
// depth's steps: 2 for the reads, rounded on a grid of 2 steps as this Mac's depth is, and 4 for the depth at the
// corners of the quads they lie in, worked out in single precision, each up to a step out, four times over across
// three quads. Where it slopes, the corners' snapping adds its share (render.GpuFacts.planeSnap).
const float LUMINEL_PLANE_ROUNDING = 6.0;

// How far the next two depths on each side of a pixel miss running straight on to its own, x before and y after.
// depths: the two before the pixel, the farther first, then the two after it, the nearer first.
vec2 luminelPlaneMisses(float depth, vec4 depths) {
    return abs(vec2(depths.y - depths.x - (depth - depths.y), depths.w - depths.z - (depths.z - depth)));
}

// The step to a pixel's neighbor on the side whose next two depths run straight on to the pixel's own within bound
// (misses, luminelPlaneMisses), as a plane's depth runs across the screen, so a pixel by a crease takes its own face's;
// where both sides or neither do, the shorter step.
vec3 luminelPlaneStep(vec3 center, vec3 before, vec3 after, vec2 misses, float bound) {
    bvec2 runs = lessThanEqual(misses, vec2(bound));
    if (runs.x == runs.y) {
        return luminelShorterStep(center, before, after);
    }
    return runs.x ? center - before : after - center;
}

// Whether a pixel lies on a crease along a row: the depths on each side run straight on to its own within bound, but
// not on through it, so it lies on both faces. depths and misses as luminelPlaneMisses'.
bool luminelOnCrease(float depth, vec4 depths, vec2 misses, float bound) {
    return all(lessThanEqual(misses, vec2(bound))) && abs(depths.y + depths.z - 2.0 * depth) > bound;
}

// A surface's unit view-space normal, turned to the camera, from a pixel's position and its steps across and up.
vec3 luminelNormal(vec3 center, vec3 across, vec3 up) {
    vec3 normal = normalize(cross(across, up));
    return dot(normal, center) > 0.0 ? -normal : normal;
}

// How far one step of a 24-bit depth tilts a surface's rebuilt normal at most, in radians, for a block of distance and
// a pixel of the screen's height over the tangent of half the view's height: 2^-24 over twice the game's near plane,
// 0.05 blocks. Measured on walls seen askew, the 99.9th percentile of the tilt was 1.06 times this at 20 blocks.
const float LUMINEL_DEPTH_TILT = 5.96e-8 / 0.1;
// The cosine deficits (1 - cos) within which a rebuilt normal is taken wholly for the world axis nearest it, 3
// degrees, and past which not at all, 10 degrees, near the camera; the shares of the depth's tilt they grow to
// farther off, half as much again and five times, so the noise's 99.9th percentile is always taken wholly; and the
// most they grow to, 15 and 25 degrees, so a free surface far off keeps its normal.
const float LUMINEL_FACE_NORMAL_WHOLLY = 0.0013705;
const float LUMINEL_FACE_NORMAL_NONE = 0.0151922;
const float LUMINEL_FACE_TILT_WHOLLY = 1.5;
const float LUMINEL_FACE_TILT_NONE = 5.0;
const float LUMINEL_FACE_NORMAL_WHOLLY_MOST = 0.0340742;
const float LUMINEL_FACE_NORMAL_NONE_MOST = 0.0936922;

// How far a rebuilt normal, turned to the world's axes, is taken for the world axis nearest it: 1 within the depth's
// noise there, 0 past a free surface's turn; reach as luminelFaceNormal's.
float luminelFaceShare(vec3 worldNormal, float reach) {
    vec3 extent = abs(worldNormal);
    float nearest = max(max(extent.x, extent.y), extent.z);
    float tilt = LUMINEL_DEPTH_TILT * reach;
    float wholly = clamp(0.5 * tilt * tilt * LUMINEL_FACE_TILT_WHOLLY * LUMINEL_FACE_TILT_WHOLLY,
        LUMINEL_FACE_NORMAL_WHOLLY, LUMINEL_FACE_NORMAL_WHOLLY_MOST);
    float none = clamp(0.5 * tilt * tilt * LUMINEL_FACE_TILT_NONE * LUMINEL_FACE_TILT_NONE, LUMINEL_FACE_NORMAL_NONE,
        LUMINEL_FACE_NORMAL_NONE_MOST);
    return 1.0 - smoothstep(wholly, none, 1.0 - nearest);
}

// A rebuilt view-space normal turned to the world axis nearest it, the more the nearer it lies (luminelFaceShare), so
// a block's face loses the hatching the depth's steps put in it at a grazing light, and a surface turned 3 to 10
// degrees is shaded as flat. reach is the distance in blocks times the screen's height in pixels over the tangent of
// half the view's height; viewToWorld, a rotation, turns view space to the world's axes.
vec3 luminelFaceNormal(vec3 normal, float reach, mat3 viewToWorld) {
    vec3 worldNormal = viewToWorld * normal;
    vec3 extent = abs(worldNormal);
    vec3 axis = step(vec3(max(max(extent.x, extent.y), extent.z)), extent) * sign(worldNormal);
    return normalize(mix(normal, axis * viewToWorld, luminelFaceShare(worldNormal, reach)));
}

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

// The bits of a segment's second w marking its color as running from one end to the other, which make that w 2 or
// more as a float, past any cosine, and the bit marking the color written as its second end's (render.LightBlocks).
const int LUMINEL_COLORS_RUN = 0x40000000;
const int LUMINEL_SECOND_BRIGHTER = 0x01000000;
// The least second w of a segment whose color runs, as a float: none of a cone's cosines reaches it.
const float LUMINEL_COLORS_RUN_FROM = 1.5;

// A light's color vec4 at a position, from its four vec4s' first three: for a segment whose color runs, the color
// at the stretch's point nearest the position, mixed straight between its ends, the brighter written in color and the
// other in second.w's low bytes against that one's brightest channel; for any other, color as it is.
vec4 luminelColorAlong(vec3 position, vec4 first, vec4 second, vec4 color) {
    if (second.w < LUMINEL_COLORS_RUN_FROM) {
        return color;
    }
    int bits = floatBitsToInt(second.w);
    vec3 other = vec3(ivec3(bits >> 16, bits >> 8, bits) & 255) / 255.0
        * max(max(color.r, color.g), color.b);
    vec3 along = second.xyz - first.xyz;
    float share = luminelAlongStretch(first.xyz - position, along, dot(along, along));
    bool secondBrighter = (bits & LUMINEL_SECOND_BRIGHTER) != 0;
    vec3 start = secondBrighter ? other : color.rgb;
    vec3 end = secondBrighter ? color.rgb : other;
    return vec4(mix(start, end, share), color.w);
}

// The clip-space position of vertex `vertex` of the lights' quad, from its two vec4s and the scene's projection: the
// rectangle's corner set up in view space and projected, so view bobbing moves the quad with the lights; the screen's
// corner for a quad covering it; one point, no quad, for none. Its depth is fixed, as a long segment can set the
// rectangle past the far plane.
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

// How much of a light a translucent surface takes, as the pass cannot tell how much of the picture there is the
// surface and how much the lit floor behind it.
const float LUMINEL_TRANSLUCENT_STRENGTH = 0.4;
// The least a translucent surface lies before what was drawn behind it, in blocks: nearer is a block's outline or a
// decal on it, drawn a hair before the surface, and keeps the surface's light.
const float LUMINEL_TRANSLUCENT_LEAST_GAP = 1.0 / 32.0;

// Texels a row of the tiles' texture: a row of tiles, each its set of lights in words side by side
// (render.TiledLights).
const int LUMINEL_TILE_ROW = 256;

// The texel of the tiles' texture numbered `at`, counting along its rows.
ivec2 luminelTileTexel(int at) {
    return ivec2(at % LUMINEL_TILE_ROW, at / LUMINEL_TILE_ROW);
}

// Whether a view-space position lies within a rectangle of view slopes (least x, least y, most x, most y): a pixel
// outside the one holding every listed light looks no tile up.
bool luminelInSlopes(vec3 position, vec4 slopes) {
    vec2 slope = position.xy / -position.z;
    return all(greaterThanEqual(slope, slopes.xy)) && all(lessThanEqual(slope, slopes.zw));
}

// The tile a view-space position falls in, counting along rows: grid the view slopes the tiles cover, size their
// columns and rows. A position past the edge falls in the edge's tile, which lists the lights reaching past it.
int luminelTile(vec3 position, vec4 grid, ivec2 size) {
    vec2 slope = position.xy / -position.z;
    ivec2 tile = clamp(ivec2(floor((slope - grid.xy) / (grid.zw - grid.xy) * vec2(size))), ivec2(0), size - 1);
    return tile.y * size.x + tile.x;
}

// A word of a set of lights from its texel, a bit a light: its bytes, the lowest in red and the highest in alpha.
int luminelWordOf(vec4 texel) {
    ivec4 bytes = ivec4(texel * 255.0 + 0.5);
    return bytes.r | (bytes.g << 8) | (bytes.b << 16) | (bytes.a << 24);
}

// Where a word's lowest set bit lies, 0 to 31, for a word not 0: that bit alone is a power of two, which a float holds
// exactly, its exponent where the bit lies, as GLSL before 4.00 has no findLSB.
int luminelLowestBit(int bits) {
    return ((floatBitsToInt(float(bits & -bits)) >> 23) & 255) - 127;
}

// Whether a light can add anything at a view-space position: within its reach and not wholly behind its facing. A
// pixel no light reaches is let go before its normal, the costly part, is rebuilt.
bool luminelReaches(vec3 position, vec4 first, vec4 second, vec4 facing) {
    vec3 toLight = luminelNearestOnStretch(position, first.xyz, second.xyz) - position;
    return dot(toLight, toLight) < first.w * first.w && luminelFacingShare(toLight, facing.xyz) > 0.0;
}

// luminelReaches, and within the light's cone.
bool luminelReachesInCone(vec3 position, vec4 first, vec4 second, vec4 facing) {
    return luminelReaches(position, first, second, facing) && luminelConeShare(position, first, second, facing) > 0.0;
}

// Whether a light standing in for its blocks' game light can change anything at a position: within its reach and
// cone, whichever way it faces, as it recolors that light behind it too.
bool luminelStandInReaches(vec3 position, vec4 first, vec4 second, vec4 facing) {
    vec3 toLight = luminelNearestOnStretch(position, first.xyz, second.xyz) - position;
    return dot(toLight, toLight) < first.w * first.w && luminelConeShare(position, first, second, facing) > 0.0;
}

// luminelShadeMeasured times what the light's cone lets through.
vec3 luminelShadeInConeMeasured(vec3 position, vec3 normal, vec4 first, vec4 second, vec4 color, vec4 facing,
    out float distanceSquared) {
    return luminelShadeMeasured(position, normal, first, second, color, facing, distanceSquared)
        * luminelConeShare(position, first, second, facing);
}

// The color one light gives a place lit from every side, as the game lights a particle: its falloff from its
// stretch's nearest point, times what its facing and its cone let through, with no surface to face it.
vec3 luminelShadeAround(vec3 position, vec4 first, vec4 second, vec4 color, vec4 facing) {
    vec3 toLight = luminelNearestOnStretch(position, first.xyz, second.xyz) - position;
    return color.rgb * (luminelFalloff(dot(toLight, toLight), first.w) * luminelFacingShare(toLight, facing.xyz)
        * luminelConeShare(position, first, second, facing));
}

// How much each light grows for all of a channel the surface already showed (luminelHeadroomBoost): 0 screens light
// as it is; 1 gives scene + light * (1 - scene^2); more clips a light near its source.
const float LUMINEL_HEADROOM_BOOST = 1.0;

// One light grown by how much of each channel the surface showed before any light (scene, from a copy taken before
// the pass), as screened light fills only the headroom left: a lone light gives scene + light * (1 + boost * scene)
// * (1 - scene). Held to 1, so screened lights still meet in any order and never pass white.
vec3 luminelHeadroomBoost(vec3 light, vec3 scene, float boost) {
    return clamp(light * (1.0 + boost * scene), 0.0, 1.0);
}

// How full a channel must be before lights adding into it are held back (luminelTogether): 0.75 leaves three warm
// lights that add to 1.5 at 0.94.
const float LUMINEL_ADD_KNEE = 0.75;

// The light several lights give a pixel together, from their sum and the sum of their fourth powers: the sum as it
// is, each channel past its knee easing into the headroom left, never past 1. The knee is LUMINEL_ADD_KNEE, or the
// fourth root of those powers where that is more, about the strongest light's own, so one light comes out as it is.
// Adding a light lowers no channel, and a channel shows what screening its lights would leave or more, within 1/255.
vec3 luminelTogether(vec3 sum, vec3 fourths) {
    vec3 knee = clamp(sqrt(sqrt(fourths)), vec3(LUMINEL_ADD_KNEE), vec3(1.0));
    vec3 room = 1.0 - knee;
    vec3 more = max(sum - knee, vec3(0.0));
    return min(sum, knee) + room * more / max(room + more, vec3(1e-6));
}

// Adds a light counting as `count` lights (api.Light.countsAs) to the sums luminelTogether reads, light what it gives
// before it grows (luminelHeadroomBoost): as that many copies of its light over the count, each grown and held alone.
void luminelAddCounted(vec3 light, vec3 scene, float boost, float count, inout vec3 sum, inout vec3 fourths) {
    vec3 copy = luminelHeadroomBoost(light / count, scene, boost);
    vec3 squared = copy * copy;
    sum += copy * count;
    fourths += squared * (squared * count);
}

// The game's light levels, 0 to 15, which are also the texels of its lightmap along each axis.
const int LUMINEL_LIGHT_LEVELS = 16;
// What a light aboard one of Sable's ships adds to its color's w, past every lightmap texel's number.
const int LUMINEL_ABOARD_SHIP = LUMINEL_LIGHT_LEVELS * LUMINEL_LIGHT_LEVELS;
// The game's light on a surface, in its brightest channel, from which a light takes on some of the surface's own color
// (luminelSurface) and from which all of it: dimmer, the 8-bit picture is too coarse to divide by and the surface is
// unknown. Only light dimmer than any room's, as under the Darkness effect, falls below.
const float LUMINEL_SURFACE_DIM = 0.015;
const float LUMINEL_SURFACE_LIT = 0.03;
// What a light is multiplied by on an unknown surface: a mid gray's share of white, about stone's.
const float LUMINEL_SURFACE_UNKNOWN = 0.4;
// The game's light on a surface, in its brightest channel, from which the surface's hue starts to count and from which
// fully: dimmer, the game shows too little color, so a light takes on only how dark the surface is.
const float LUMINEL_HUE_DIM = 0.2;
const float LUMINEL_HUE_LIT = 0.35;
// The brightest channel of a surface's own color that counts as white, taking a light whole: white concrete's.
const float LUMINEL_SURFACE_WHITE = 0.84;
// How bright a pixel must be on screen, in its brightest channel, before its hue starts to count and before it counts
// fully: darker, 8-bit rounding is most of its hue.
const float LUMINEL_SURFACE_UNSEEN = 0.04;
const float LUMINEL_SURFACE_SEEN = 0.08;
// The least game light taken in a channel, one 8-bit step, so a channel the lightmap leaves at 0 never divides by 0.
const float LUMINEL_SURFACE_LEAST_LIGHT = 1.0 / 255.0;
// How much more of a light a surface shows right by its source than its own color lets it, times the share of white
// the surface reaches (luminelOnSurface): real light climbs steeply near its source where this falloff stays flat.
const float LUMINEL_NEAR_SOURCE_GAIN = 6.0;
// How far from a light's stretch that gain reaches, in blocks: it falls as exp(-(distance / reach)^2), so a light
// hung at a lamp's height gains next to nothing on the floor.
const float LUMINEL_NEAR_SOURCE_REACH = 1.0;
// How far a pixel's share of white may lie from its face's color's, over it, and still grow as one of the face's
// texels: in deviations of the face's texture, past what the game light's model and the picture's rounding leave
// uncertain. Beyond, as an entity in the block's cell, it grows by its own.
const float LUMINEL_FACE_SPREAD = 4.0;
const float LUMINEL_FACE_ROUNDING = 0.1;

// The whole number written in a light's color's w. Not rounded: from 2^23 on, which it passes, adding a half is itself
// rounded, to the even number, and makes every odd one the next.
int luminelWritten(vec4 color) {
    return int(color.w);
}

// The game's lightmap texel for where a light hangs, from its color's w: across the block light, up the sky light. A
// surface beyond the grid of the game's light round the camera is taken to lie in that light.
ivec2 luminelGameLightTexel(vec4 color) {
    int levels = luminelWritten(color) % LUMINEL_ABOARD_SHIP;
    return ivec2(levels / LUMINEL_LIGHT_LEVELS, levels - levels / LUMINEL_LIGHT_LEVELS * LUMINEL_LIGHT_LEVELS);
}

// Whether a light lies aboard one of Sable's ships, whose blocks the game lights by their plot, not the camera's grid.
bool luminelAboardShip(vec4 color) {
    return luminelWritten(color) / LUMINEL_ABOARD_SHIP % 2 == 1;
}

// What a light placed standing in for its block's own game light (Light.standingIn) adds to its color's w, past a
// ship's mark: once, once more for each step of how far it has taken over its blocks' game light, and
// LUMINEL_STAND_IN_STEPS + 1 times for each step of its fade (render.LightBlocks).
const int LUMINEL_STANDS_IN = 2 * LUMINEL_ABOARD_SHIP;
const int LUMINEL_STAND_IN_STEPS = 63;
const int LUMINEL_STAND_IN_FADE_STEPS = 255;
// How bright a light is drawn against its color and intensity (render.LightBlocks.BRIGHTNESS), which its strength for
// standing in is not.
const float LUMINEL_BRIGHTNESS = 0.6;

bool luminelStandsIn(vec4 color) {
    return color.w > float(LUMINEL_STANDS_IN) - 0.5;
}

// A standing-in light's marks past the first: its share's steps and its fade's.
int luminelStandInMarks(vec4 color) {
    return max(luminelWritten(color) / LUMINEL_STANDS_IN - 1, 0);
}

// How far a standing-in light has taken its blocks' game light over, 0 to 1, from its marks.
float luminelStandInTakenOver(vec4 color) {
    int marks = luminelStandInMarks(color);
    int steps = LUMINEL_STAND_IN_STEPS + 1;
    return float(marks - marks / steps * steps) / float(LUMINEL_STAND_IN_STEPS);
}

// A standing-in light's fade, 0 to 1 and at least a step, from its marks: its color carries it, and its share too.
float luminelStandInFade(vec4 color) {
    return max(float(luminelStandInMarks(color) / (LUMINEL_STAND_IN_STEPS + 1)), 1.0)
        / float(LUMINEL_STAND_IN_FADE_STEPS);
}

// How far a standing-in light stands in for its blocks' game light now: how far it has taken them over, times its fade.
float luminelStandInShare(vec4 color) {
    return luminelStandInTakenOver(color) * luminelStandInFade(color);
}

// The least part of its blocks' game light a light's strength is worked out against: a step of a byte's.
const float LUMINEL_LEAST_PART = 1.0 / 255.0;

// A standing-in light's strength at a place, 0 to 1, color its color vec4 there (luminelColorAlong): its brightest
// channel over its fade, its part times its count (luminelCountedPart) and LUMINEL_BRIGHTNESS, held to 1. The fade is
// kept in 255 steps where the color carries it exactly, so a light just fading in is off by a step's share of its fade
// (a fifth at 0.01), unseen there.
float luminelStandInStrength(vec4 color, float part) {
    return min(max(max(color.r, color.g), color.b)
        / (luminelStandInFade(color) * max(part, LUMINEL_LEAST_PART) * LUMINEL_BRIGHTNESS), 1.0);
}

// The own color of the block a pixel's surface belongs to (luminelBlockColor): its color on the face the pixel
// shows, how much its texture varies round that color (the deviation of its texels over their mean), how far the
// color counts against the picture, and how far it is known, whatever the picture shows; all 0 for a pixel whose block
// has none.
struct LuminelBlock {
    vec3 color;
    float contrast;
    float counts;
    float known;
};

// How far the rounding of the picture's 8-bit steps counts against a block's texture, in steps: at 0.15 blackstone
// keeps its pattern where the picture holds two levels of it.
const float LUMINEL_SURFACE_ROUNDING = 0.15;
// How many of the picture's steps a block's color spans where half the picture's reading counts whatever the block's
// texture: so many steps round to no contour a light would show.
const float LUMINEL_SURFACE_FINE = 64.0;

// How far the picture's reading of a surface counts against its block's own color, at the game's light on it
// (lightOn): by how much of what the picture shows the block's texture explains against the picture's rounding, and
// wholly once the picture's steps are fine against the color. Both are told by the color's brightest channel as
// the picture shows it, in steps.
float luminelPictureCounts(LuminelBlock block, vec3 lightOn) {
    vec3 shows = block.color * lightOn * 255.0;
    float steps = max(max(shows.r, shows.g), shows.b);
    float varies = block.contrast * steps;
    float masked = varies * varies / (varies * varies + LUMINEL_SURFACE_ROUNDING * LUMINEL_SURFACE_ROUNDING);
    float fine = steps * steps / (steps * steps + LUMINEL_SURFACE_FINE * LUMINEL_SURFACE_FINE);
    return 1.0 - (1.0 - masked) * (1.0 - fine);
}

// How far a pixel shows past what white would under the game's light on it, in its farthest channel, from where it
// starts to count as glowing by its own light, as text the game draws full-bright does, and from where wholly.
const float LUMINEL_GLOWS_FROM = 0.1;
const float LUMINEL_GLOWS = 0.2;

// How far a pixel glows by its own light, by how far it shows past white under the game's light on it (lightOn, its
// shading counted).
float luminelGlows(vec3 scene, vec3 lightOn) {
    vec3 past = scene - lightOn;
    return smoothstep(LUMINEL_GLOWS_FROM, LUMINEL_GLOWS, max(max(past.r, past.g), past.b));
}

// What a surface's color is judged by (luminelSurface): xyz the game's light on it without the lightmap's flicker
// (steadyLight), its shading counted, w that light's brightest channel, both full where the pixel glows by its own
// light (glows), as it was drawn.
vec4 luminelJudgedLight(vec3 steadyLight, float shading, float glows) {
    return mix(vec4(max(steadyLight * shading, vec3(LUMINEL_SURFACE_LEAST_LIGHT)),
        max(max(steadyLight.r, steadyLight.g), steadyLight.b)), vec4(1.0), glows);
}

// The surface's own color, what of the game's light on it the picture shows: scene (what it showed before any light)
// over the game's light on it and the game's shading (luminelGameLightAt), weighed against the block's own color as
// luminelPictureCounts says; luminelSurface's color before it is taken against white.
vec3 luminelOwnColor(vec3 scene, vec3 gameLight, vec3 steadyLight, float shading, LuminelBlock block) {
    float glows = luminelGlows(scene, steadyLight * shading);
    vec3 lightOn = mix(max(gameLight * shading, vec3(LUMINEL_SURFACE_LEAST_LIGHT)), vec3(1.0), glows);
    vec4 judged = luminelJudgedLight(steadyLight, shading, glows);
    float light = judged.w;
    float hued = smoothstep(LUMINEL_HUE_DIM, LUMINEL_HUE_LIT, light);
    float seen = hued
        * smoothstep(LUMINEL_SURFACE_UNSEEN, LUMINEL_SURFACE_SEEN, max(max(scene.r, scene.g), scene.b));
    vec3 own = scene / lightOn;
    // The block's color, a gray as bright while the game's light is too dim for a hue, as the picture's reading is:
    // a lamp in a dark room keeps its own color on a wall of any other.
    float blockBrightest = max(max(block.color.r, block.color.g), block.color.b);
    vec3 color = mix(vec3(LUMINEL_SURFACE_UNKNOWN * LUMINEL_SURFACE_WHITE),
        mix(vec3(blockBrightest), block.color, hued), block.counts);
    float counts = mix(smoothstep(LUMINEL_SURFACE_DIM, LUMINEL_SURFACE_LIT, light),
        luminelPictureCounts(block, judged.xyz), block.counts);
    // Too dim for a hue, the picture says only how bright the pixel is against that color.
    float against = max(max(own.r, own.g), own.b)
        / max(max(max(color.r, color.g), color.b), LUMINEL_SURFACE_LEAST_LIGHT);
    return color + (mix(color * against, own, seen) - color) * counts;
}

// What each light is multiplied by on a surface, so it takes on the surface's own color (luminelOwnColor) against white
// (LUMINEL_SURFACE_WHITE). A plain block in dim light is its one color, free of the contours of the picture's few dark
// levels; a patterned one keeps its pattern, and every block the picture's detail where the light is bright. A pixel
// without a block's color is a mid gray until the game's light shows anything. Where the game's light is too dim for a
// hue (LUMINEL_HUE_DIM) a surface gives only its brightness, the block's color and the picture alike, so a dark room's
// walls keep their texture and a lamp its own color on them. A pixel glowing by its own light was drawn in full light,
// as the game draws such art full-bright. What it judges by, those shares and the glow, is the game's light without the
// lightmap's flicker (steadyLight), so it holds still while that light flickers; the picture is divided by the light as
// it flickers, as the picture holds it.
vec3 luminelSurface(vec3 scene, vec3 gameLight, vec3 steadyLight, float shading, LuminelBlock block) {
    vec3 known = luminelOwnColor(scene, gameLight, steadyLight, shading, block);
    return known / max(max(max(known.r, known.g), known.b), LUMINEL_SURFACE_WHITE);
}

// How a surface grows a light near its source, worked out once a surface (luminelOnSurface): x the gain right at the
// source, LUMINEL_NEAR_SOURCE_GAIN times its share of white, 0 at white; y the most a light grows, till that share
// shows white, and 1 wherever x is 0, as luminelOnSurface takes y at every distance there; z how fast the growth
// slows. The share is its face's color's as far as that is known and the pixel reads as one of the face's texels, so
// they grow alike and keep their texture; else the pixel's own, and its texels would each reach white alone and turn
// one flat color. So in the surface grid (near, luminelGameLightNear) z slows them as far as they do not read so, and a
// brighter one stays the brighter: a mob's, also where it stands in a block's cell, a player's, a plant's, a block
// entity's, a ship's, a moving block's, one of a section not read yet, or a speck unlike the rest of its face. Past the
// grid no block's color is known.
vec3 luminelNearSource(vec3 surface, LuminelBlock block, float near) {
    float own = max(max(surface.r, surface.g), surface.b);
    float faceShare = min(max(max(block.color.r, block.color.g), block.color.b) / LUMINEL_SURFACE_WHITE, 1.0);
    float apart = (own / max(faceShare, LUMINEL_SURFACE_LEAST_LIGHT) - 1.0)
        / (LUMINEL_FACE_SPREAD * block.contrast + LUMINEL_FACE_ROUNDING);
    float reads = block.known * exp(-apart * apart);
    float brightest = mix(own, faceShare, reads);
    float gain = brightest < 1.0 ? LUMINEL_NEAR_SOURCE_GAIN * brightest : 0.0;
    float most = brightest > 0.0 ? 1.0 / brightest : 1.0;
    return vec3(gain, most, gain * brightest * max(near - reads, 0.0));
}

// The color one light shows on a surface: light and distanceSquared from luminelShadeMeasured, times luminelSurface's
// surface, grown within about a block of its source by nearSource but the face never past what white shows, so a strip
// lights gray concrete by it in its color while black wool stays dark. The surface's hue is kept.
vec3 luminelOnSurface(vec3 light, vec3 surface, vec3 nearSource, float distanceSquared) {
    float gain = nearSource.y;
    if (nearSource.x > 0.0) {
        float near = exp(-distanceSquared / (LUMINEL_NEAR_SOURCE_REACH * LUMINEL_NEAR_SOURCE_REACH));
        gain = min((1.0 + nearSource.x * near) / (1.0 + nearSource.z * near), nearSource.y);
    }
    return light * surface * gain;
}
