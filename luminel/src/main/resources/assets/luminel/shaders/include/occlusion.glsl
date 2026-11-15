// Luminel's shadows, the same on every Minecraft version: each light's rays marched through the grid of blocks that
// stop light round the camera (render.OcclusionGrid), for the lights that ask for shadows. A version's light shader
// imports it after luminel:lighting.glsl, whose LUMINEL_FACING_LIFT and luminelNearestOnStretch it uses, and defines
// luminelGridTexel and luminelBrickTexel, reading the grid as that version binds it.
//
// The grid holds 8 by 8 by 8 sections round the camera's section, from four before it to three after on each axis, one
// bit a block, the same bytes on every version: a section's 512 bytes start at its slot,
// ((sy & 7) * 8 + (sz & 7)) * 8 + (sx & 7), times 512, and a block's bit within them is
// ((y & 15) * 16 + (z & 15)) * 16 + (x & 15), the lowest bit of each byte first. A section outside the grid counts as
// clear, as does one not read yet. Its coarse level holds a bit for each brick of 4 by 4 by 4 blocks that holds any
// block that stops light, a section's 64 in 8 bytes at its slot times 8, a brick's bit
// (((y & 15) >> 2) * 4 + ((z & 15) >> 2)) * 4 + ((x & 15) >> 2), so that a ray leaps a brick of air whole.
//
// Places are in blocks from the least corner of the block the camera is in, so that no float holds a coordinate far out
// in the world: a block is the camera's block, as whole numbers, plus the floor of such a place; the walk itself goes
// in blocks from the grid's least block, where every block it visits is a small whole number.

// Four of the grid's bytes, the texel'th four, each from 0 to 1 as an RGBA8 texel holds them, and likewise four of its
// bricks' bytes; each version's shader defines them, as it binds the grid.
vec4 luminelGridTexel(int texel);
vec4 luminelBrickTexel(int texel);

// The grid's edge in sections, and how many of them lie before the camera's own on each axis.
const int LUMINEL_GRID_SECTIONS = 8;
const int LUMINEL_GRID_SECTIONS_BEFORE = 4;
// A section's edge in blocks, and the grid's.
const int LUMINEL_SECTION_BLOCKS = 16;
const int LUMINEL_GRID_BLOCKS = LUMINEL_GRID_SECTIONS * LUMINEL_SECTION_BLOCKS;
// A section's bytes in the grid: 4096 blocks, a bit each; and in its coarse level: 64 bricks, a bit each.
const int LUMINEL_GRID_SECTION_BYTES = 512;
const int LUMINEL_BRICK_SECTION_BYTES = 8;
// A brick's edge in blocks.
const int LUMINEL_BRICK_BLOCKS = 4;
// The most steps a ray takes, a block or a brick of air each: a ray of reach 32 crosses at most 58 block edges.
const int LUMINEL_MOST_STEPS = 64;
// How far off a lit surface its rays start, along its normal, in blocks, so that they leave the surface's own block
// where depth rebuilt the normal a little askew.
const float LUMINEL_RAY_LIFT = 0.05;
// How far outside a solid block a light set inside it seems to shine from, in blocks.
const float LUMINEL_OUT_OF_BLOCK = 0.01;
// How deep inside a solid block a light must lie to shine from all round it, as one set in a lamp, in blocks; one
// nearer a face, as the end of a strip run into the corner of a room, shines from that face, so that the block does
// not pass its light on to the far side of a wall.
const float LUMINEL_LAMP_DEPTH = 0.25;
// How far from the camera, in blocks, shadows start to fade out, and where they are gone: the grid holds every block
// within 48 blocks of the camera, so a ray from a surface nearer than that sees the blocks between it and its light.
const float LUMINEL_SHADOWS_FADE_FROM = 40.0;
const float LUMINEL_SHADOWS_GONE_AT = 48.0;
// The least a light must add to some channel for its rays to be marched: less does not show on an 8-bit target.
const float LUMINEL_FAINTEST = 1.0 / 255.0;

// A pixel as its rays see the grid: the surface's place and where its rays start, in blocks from the corner of the
// camera's block, and how much its shadows count, 1 near the camera, fading to 0 by LUMINEL_SHADOWS_GONE_AT.
struct LuminelRays {
    vec3 surface;
    vec3 start;
    float weight;
};

// A view-space position as a place in blocks from the corner of the camera's block: viewToWorld takes view space back
// to world positions relative to the camera, and cameraFraction is where in its block the camera is.
vec3 luminelGridPlace(vec3 view, mat4 viewToWorld, vec3 cameraFraction) {
    return (viewToWorld * vec4(view, 1.0)).xyz + cameraFraction;
}

// The grid's least block in world coordinates, as whole numbers: four sections before the camera's on each axis.
ivec3 luminelGridLeast(ivec3 cameraBlock) {
    return ((cameraBlock >> 4) - LUMINEL_GRID_SECTIONS_BEFORE) * LUMINEL_SECTION_BLOCKS;
}

// The slot of the section holding a block, by the block's place from the grid's least block, whose section is given.
int luminelSlot(ivec3 inGrid, ivec3 leastSection) {
    ivec3 slot = (leastSection + (inGrid >> 4)) & (LUMINEL_GRID_SECTIONS - 1);
    return (slot.y * LUMINEL_GRID_SECTIONS + slot.z) * LUMINEL_GRID_SECTIONS + slot.x;
}

// Whether a block, by its place from the grid's least block, lies outside the grid.
bool luminelOutsideGrid(ivec3 inGrid) {
    return any(greaterThanEqual(uvec3(inGrid), uvec3(LUMINEL_GRID_BLOCKS)));
}


// Whether a block stops light, by its place from the grid's least block, inside the grid, and the slot of its section.
bool luminelStopsLightInSlot(ivec3 inGrid, int slot) {
    ivec3 inSection = inGrid & (LUMINEL_SECTION_BLOCKS - 1);
    int byteAt = slot * LUMINEL_GRID_SECTION_BYTES + (inSection.y * LUMINEL_SECTION_BLOCKS + inSection.z) * 2
        + (inSection.x >> 3);
    vec4 texel = luminelGridTexel(byteAt >> 2);
    return ((int(texel[byteAt & 3] * 255.0 + 0.5) >> (inSection.x & 7)) & 1) != 0;
}

// Whether the brick holding a block, by the block's place from the grid's least block, inside the grid, and the slot
// of its section, holds no block that stops light.
bool luminelBrickClearInSlot(ivec3 inGrid, int slot) {
    ivec3 inSection = (inGrid & (LUMINEL_SECTION_BLOCKS - 1)) >> 2;
    int brick = (inSection.y * 4 + inSection.z) * 4 + inSection.x;
    int byteAt = slot * LUMINEL_BRICK_SECTION_BYTES + (brick >> 3);
    vec4 texel = luminelBrickTexel(byteAt >> 2);
    return ((int(texel[byteAt & 3] * 255.0 + 0.5) >> (brick & 7)) & 1) == 0;
}

// Whether a block, by its world coordinates, stops light, as the grid round the camera's block holds it; one outside
// the grid does not.
bool luminelStopsLight(ivec3 block, ivec3 cameraBlock) {
    ivec3 least = luminelGridLeast(cameraBlock);
    ivec3 inGrid = block - least;
    return !luminelOutsideGrid(inGrid) && luminelStopsLightInSlot(inGrid, luminelSlot(inGrid, least >> 4));
}

// A block of a walk held back, on each axis it moves along, from going past the last block's place there.
ivec3 luminelNotPast(ivec3 block, ivec3 last, ivec3 stride) {
    return ivec3(stride.x > 0 ? min(block.x, last.x) : max(block.x, last.x),
        stride.y > 0 ? min(block.y, last.y) : max(block.y, last.y),
        stride.z > 0 ? min(block.z, last.z) : max(block.z, last.z));
}

// Whether the straight line between two places, in blocks from the corner of the camera's block, passes through a
// block that stops light between the blocks the two places are in, which never count: a walk from block to block
// along the line (Amanatides and Woo's), crossing each edge the line crosses, so exact for whole blocks, which leaps
// each brick of air it comes to whole. It works in blocks from the grid's least block, where the walk is in whole
// numbers; t runs from 0 at `from` to 1 at `to`. The walk never goes past the last block's place on any axis, so a
// target lying on a block's face, as a lamp's is, is never walked through when the floats round its face short of it.
// The slot of a block's section is found only as the walk enters a brick, and a brick outside the grid is air.
bool luminelBlocked(vec3 from, vec3 to, ivec3 cameraBlock) {
    ivec3 least = luminelGridLeast(cameraBlock);
    ivec3 leastSection = least >> 4;
    vec3 shift = vec3(cameraBlock - least);
    vec3 start = from + shift;
    vec3 along = to - from;
    ivec3 block = ivec3(floor(start));
    ivec3 last = ivec3(floor(to + shift));
    ivec3 stride = ivec3(sign(along));
    bvec3 moving = notEqual(stride, ivec3(0));
    vec3 ahead = vec3(greaterThan(along, vec3(0.0)));
    vec3 perBlock = 1.0 / max(abs(along), vec3(1e-6));
    vec3 toEdge = mix(vec3(1e30), abs(vec3(block) + ahead - start) * perBlock, moving);
    ivec3 brick = block >> 2;
    int slot = luminelSlot(block, leastSection);
    bool brickClear = luminelOutsideGrid(block) || luminelBrickClearInSlot(block, slot);
    bool first = true;
    for (int steps = 0; steps < LUMINEL_MOST_STEPS; steps++) {
        if (!first && all(equal(block, last))) {
            return false;
        }
        if (any(notEqual(block >> 2, brick))) {
            brick = block >> 2;
            slot = luminelSlot(block, leastSection);
            brickClear = luminelOutsideGrid(block) || luminelBrickClearInSlot(block, slot);
        }
        if (brickClear) {
            vec3 brickFar = vec3(brick * LUMINEL_BRICK_BLOCKS) + ahead * float(LUMINEL_BRICK_BLOCKS);
            vec3 brickEdges = mix(vec3(1e30), abs(brickFar - start) * perBlock, moving);
            float leave = min(min(brickEdges.x, brickEdges.y), brickEdges.z);
            if (leave >= 1.0) {
                return false;
            }
            ivec3 beyond = brick * LUMINEL_BRICK_BLOCKS + ivec3(ahead) * (LUMINEL_BRICK_BLOCKS + 1) - 1;
            block = ivec3(floor(start + along * leave));
            if (brickEdges.x == leave) {
                block.x = beyond.x;
            } else if (brickEdges.y == leave) {
                block.y = beyond.y;
            } else {
                block.z = beyond.z;
            }
            block = luminelNotPast(block, last, stride);
            toEdge = mix(vec3(1e30), abs(vec3(block) + ahead - start) * perBlock, moving);
            first = false;
            continue;
        }
        if (!first && luminelStopsLightInSlot(block, slot)) {
            return true;
        }
        first = false;
        vec3 nextEdge = mix(vec3(1e30), toEdge, notEqual(block, last));
        float t = min(min(nextEdge.x, nextEdge.y), nextEdge.z);
        if (t >= 1.0) {
            return false;
        }
        if (nextEdge.x == t) {
            block.x += stride.x;
            toEdge.x += perBlock.x;
        } else if (nextEdge.y == t) {
            block.y += stride.y;
            toEdge.y += perBlock.y;
        } else {
            block.z += stride.z;
            toEdge.z += perBlock.z;
        }
    }
    return false;
}

// The place just outside the face of the block with its least corner at `corner` that lies nearest `shine`, a place
// inside that block.
vec3 luminelOutOfNearestFace(vec3 shine, vec3 corner) {
    vec3 inBlock = shine - corner;
    vec3 toFace = min(inBlock, 1.0 - inBlock);
    vec3 beyond = mix(corner - LUMINEL_OUT_OF_BLOCK, corner + 1.0 + LUMINEL_OUT_OF_BLOCK, step(0.5, inBlock));
    if (toFace.x <= toFace.y && toFace.x <= toFace.z) {
        return vec3(beyond.x, shine.yz);
    }
    return toFace.y <= toFace.z ? vec3(shine.x, beyond.y, shine.z) : vec3(shine.xy, beyond.z);
}

// The place a ray from a surface aims at to see a light shining from `shine`: that place, unless a block that stops
// light holds it. Then a light near a face of that block, as the end of a strip run into a wall, shines from just
// outside that face; and a light deep inside it, as one set in a lamp block, from the point of the block nearest the
// surface, just outside it, so the lamp's own block hides the light from nothing round it.
vec3 luminelRayTarget(vec3 shine, vec3 surface, ivec3 cameraBlock) {
    vec3 corner = floor(shine);
    if (!luminelStopsLight(cameraBlock + ivec3(corner), cameraBlock)) {
        return shine;
    }
    vec3 inBlock = shine - corner;
    vec3 toFace = min(inBlock, 1.0 - inBlock);
    if (min(min(toFace.x, toFace.y), toFace.z) < LUMINEL_LAMP_DEPTH) {
        return luminelOutOfNearestFace(shine, corner);
    }
    vec3 onBlock = clamp(surface, corner, corner + 1.0);
    vec3 outward = surface - onBlock;
    float apart = length(outward);
    return apart > 0.0 ? onBlock + outward * (LUMINEL_OUT_OF_BLOCK / apart) : shine;
}

// The share of a light's stretch, from first to second, that a surface sees past the blocks between, its rays
// starting at start, each place lifted by `lift` as a facing light shines from before its strip: one ray to the
// nearest point, all of it when that is clear; behind a block, two rays more, to the points of the stretch as far
// either way along it as the surface is from it, and the share of the three that are clear, a soft edge behind posts.
// A point light has its one ray.
float luminelSeen(vec3 surface, vec3 start, vec3 first, vec3 second, vec3 lift, ivec3 cameraBlock) {
    vec3 nearest = luminelNearestOnStretch(surface, first, second);
    if (!luminelBlocked(start, luminelRayTarget(nearest + lift, surface, cameraBlock), cameraBlock)) {
        return 1.0;
    }
    vec3 along = second - first;
    float stretch = length(along);
    if (stretch <= 0.0) {
        return 0.0;
    }
    vec3 way = along / stretch;
    float at = dot(nearest - first, way);
    float spread = distance(start, nearest);
    float seen = 0.0;
    for (int side = -1; side <= 1; side += 2) {
        vec3 aside = first + way * clamp(at + float(side) * spread, 0.0, stretch);
        seen += luminelBlocked(start, luminelRayTarget(aside + lift, surface, cameraBlock), cameraBlock) ? 0.0 : 1.0;
    }
    return seen / 3.0;
}

// A pixel's rays, from its view-space position and normal, set up once for every light of its quad.
LuminelRays luminelRays(vec3 position, vec3 normal, mat4 viewToWorld, vec3 cameraFraction) {
    vec3 surface = luminelGridPlace(position, viewToWorld, cameraFraction);
    vec3 start = surface + mat3(viewToWorld) * normal * LUMINEL_RAY_LIFT;
    float weight = 1.0 - smoothstep(LUMINEL_SHADOWS_FADE_FROM, LUMINEL_SHADOWS_GONE_AT, length(position));
    return LuminelRays(surface, start, weight);
}

// How much of one light reaches a pixel past the blocks between, from 0 to 1: lit is what luminelShade gave for it, and
// first, second and facing its vec4s as luminel:lighting.glsl packs them, second.w 1 for a light whose shadows are
// marched. All of it reaches for a light without shadows, one too faint to show, or a pixel beyond the grid.
float luminelVisibility(LuminelRays rays, vec3 lit, vec4 first, vec4 second, vec4 facing, mat4 viewToWorld,
    vec3 cameraFraction, ivec3 cameraBlock) {
    if (second.w < 0.5 || rays.weight <= 0.0 || max(max(lit.r, lit.g), lit.b) <= LUMINEL_FAINTEST) {
        return 1.0;
    }
    vec3 lift = mat3(viewToWorld) * facing.xyz * LUMINEL_FACING_LIFT;
    float seen = luminelSeen(rays.surface, rays.start, luminelGridPlace(first.xyz, viewToWorld, cameraFraction),
        luminelGridPlace(second.xyz, viewToWorld, cameraFraction), lift, cameraBlock);
    return mix(1.0, seen, rays.weight);
}
