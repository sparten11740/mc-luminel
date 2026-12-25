// The uniform blocks every shader of Luminel's lights reads on every version, as render.LightBlocks and
// render.VisibilityVolumes write them, and what reads a light out of them, and a pixel's lights out of its tile and
// depth bin. Imported after light_inputs.glsl and occlusion.glsl, with MAX_LIGHTS, 256, defined, and
// LUMINEL_SHIP_SHADOWS with MAX_SHIP_SHADOWS where a version reads Sable's ships' shadows.

// Rows of four ints in the frame's block, in a light's shadow entry and in a ship entry.
#ifdef MASKS
#define FRAME_ROWS 770
#else
#define FRAME_ROWS 512
#endif
#define SHADOW_ROWS 3
#define SHIP_SHADOW_ROWS 6

// The bits of what the scene holds, in the frame's block: the game's fog over it, and opaque particles drawn before
// this frame's pass carrying LUMINEL_PARTICLE_MARK.
#define LUMINEL_SCENE_FOGGED 1
#define LUMINEL_SCENE_MARKED 2
// The play tests' bits keeping every normal as rebuilt from the depth, and having the pass read the depth as a 24-bit
// buffer holds it at 3840 by 2054 pixels; the bit having the sky's light yield to the lights (depth_lights.glsl's
// skyYielded), for the stand-in variant alone, and the play tests' bit keeping it whole there, its sky part zeroed;
// the play tests' bit having the pass read every block's texel of the game light's grids, as before neighbors sharing
// a texel shared its read.
#define LUMINEL_NORMALS_REBUILT 4
#define LUMINEL_DEPTH_COARSE 8
#define LUMINEL_MOON_YIELD 16
#define LUMINEL_SKY_KEPT 32
#define LUMINEL_EVERY_TEXEL 64
// Bits saying a light's visibility volume this frame holds a color a cell, and a light has a ship entry: a light's
// entry is looked up for either only where the frame holds any (render.VisibilityVolumes.entryBits).
#define LUMINEL_VOLUMES_COLORED 128
#define LUMINEL_SHIP_ENTRIES 256
// The bit saying a stand-in frame is split by distance: its once variant draws only pixels nearer than
// LUMINEL_SURFACE_ONCE_WITHIN, marking them, and the per-light variant the rest (depth_lights.glsl).
#define LUMINEL_SURFACES_SPLIT 512
// The bit having the pass leave pixels marked LUMINEL_FULL_BRIGHT_MARK as drawn.
#define LUMINEL_SCENE_FULL_BRIGHT 1024
// The bit saying a light this frame counts as more than one, whose count is read only then (luminelCounted).
#define LUMINEL_COUNTED 2048
// The bit saying a light this frame stands in aboard a ship, whose blocks there are read only then
// (luminelAboardSources).
#define LUMINEL_ABOARD_SOURCES 4096
// The play tests' bit having a pixel on a light's own block shaded with the lights standing in, as before it skipped
// them (depth_lights.glsl's ownSkipped).
#define LUMINEL_OWN_SHADED 8192
// The bit saying a light reaches farther than others may (api.SpotLight.farReach), so its shadows count everywhere.
#define LUMINEL_FAR_ENTRIES 16384
// The bits past those hold the frame's light spacing (render.LightDetail): 1 where every pixel is shaded, else every
// so many pixels of every so many rows, 2 to 4 (depth_lights.glsl's HALF_LIGHT).
#define LUMINEL_SPACING_SHIFT 15
#define LUMINEL_SPACING_MASK 7

// The alpha Luminel's particle shader gives an opaque particle drawn before the lights' pass, as from 26.1 or under
// Iris without a pack, which that pass then leaves alone: 254 of 255, where the game's opaque geometry writes 255.
const float LUMINEL_PARTICLE_MARK = 254.0 / 255.0;
// The alpha a mod's opaque, unblended draw leaves in the picture to keep its pixels as drawn, unlit by the pass.
const float LUMINEL_FULL_BRIGHT_MARK = 253.0 / 255.0;

layout(std140) uniform LuminelFrame {
    // Rows, floats unless marked: 0 the screen's size in pixels, the light count (int), 1 for zero-to-one depth (int);
    // 1 the depth where nothing was drawn (1, or 0 reversed), 1 when a light has shadows, what the scene holds
    // (LUMINEL_SCENE_, the entries' and play-test bits, the light spacing), the mask's place in the volumes' texture,
    // x | y << 16 (ints);
    // 2-5 the columns of the matrix from view space to world relative to the camera; 6 the camera within its block, the
    // dimension's down-facing shade; 7 the camera's block modulo the game light grid's edge, the up-facing shade; 8 the
    // tiles' rectangle of view slopes; 9 the rectangle holding every listed light;
    // 10 the tiles' columns and rows, the lights reaching round the camera and the words a tile's set takes (ints);
    // 11 the mask's window's least block from the camera's block and the lights whose bits hold good (ints); 12 the
    // depth bins' scale (floats) and the last bin (int); 13-76 each bin's set of lights; 77-78 the set of the lights
    // standing in (render.TiledLights.writeBins); 79 how far a plane's depths may miss a straight line for each step
    // of their slope (float, render.GpuFacts.planeSnap), then the table of the blocks lights standing in lie in: the
    // tiles' texture's row it starts at, its slots and the most probes a key takes (ints, luminelOwnBlock); then each
    // light's part, stand-in box, count and blocks aboard a ship, from LUMINEL_PARTS_ROW on, the set of the lights
    // shining through a mask and each light's mask.
    ivec4 Frame[FRAME_ROWS];
};

layout(std140) uniform LuminelLights {
    // Four vec4s a light, packed as luminel:lighting.glsl says.
    vec4 Lights[MAX_LIGHTS * 4];
};

layout(std140) uniform LuminelShadows {
    // Three rows a light: a LuminelShadow's two vec4s and its ivec4 (render.VisibilityVolumes).
    ivec4 Shadows[MAX_LIGHTS * SHADOW_ROWS];
};

#ifdef LUMINEL_SHIP_SHADOWS
layout(std140) uniform LuminelShipShadows {
    // Six rows a ship entry, numbered from 1 in the last int of the light's shadow entry: a LuminelShipShadow's five
    // vec4s and its ivec4.
    ivec4 ShipShadows[MAX_SHIP_SHADOWS * SHIP_SHADOW_ROWS];
};
#endif

LuminelShadow shadowOf(int light) {
    int row = light * SHADOW_ROWS;
    return LuminelShadow(intBitsToFloat(Shadows[row]), intBitsToFloat(Shadows[row + 1]), Shadows[row + 2]);
}

#ifdef LUMINEL_SHIP_SHADOWS
// A ship entry, by its number counted from 1.
LuminelShipShadow shipShadowOf(int entry) {
    int row = (entry - 1) * SHIP_SHADOW_ROWS;
    return LuminelShipShadow(intBitsToFloat(ShipShadows[row]), intBitsToFloat(ShipShadows[row + 1]),
        intBitsToFloat(ShipShadows[row + 2]), intBitsToFloat(ShipShadows[row + 3]),
        intBitsToFloat(ShipShadows[row + 4]), ShipShadows[row + 5]);
}

// How much of a light a ship's blocks let reach a pixel, by its ship entry's number: all of it without one (0).
float shipVisibility(LuminelVolumePlace at, vec3 lit, int entry) {
    return entry > 0 ? luminelShipVisibility(at, lit, shipShadowOf(entry)) : 1.0;
}
#endif

// Whether a pixel of the scene is a particle Luminel's particle shader has lit already: marked, in a frame that drew
// any.
bool luminelMarkedParticle(vec4 seen) {
    return (Frame[1].z & LUMINEL_SCENE_MARKED) != 0 && abs(seen.a - LUMINEL_PARTICLE_MARK) < 0.5 / 255.0;
}

// Whether a pixel of the scene is a surface a mod marked full-bright, in a frame that honours the mark.
bool luminelMarkedFullBright(vec4 seen) {
    return (Frame[1].z & LUMINEL_SCENE_FULL_BRIGHT) != 0 && abs(seen.a - LUMINEL_FULL_BRIGHT_MARK) < 0.5 / 255.0;
}

// Whether the pass leaves a pixel of the scene as drawn: a particle lit already or a surface marked full-bright.
bool luminelLeftAsDrawn(vec4 seen) {
    if (luminelMarkedParticle(seen)) {
        return true;
    }
    return luminelMarkedFullBright(seen);
}

// A light's color vec4 at a view-space position: at the nearest point of a segment whose color runs, else as written
// (luminelColorAlong).
vec4 colorAt(int light, vec3 position) {
    return luminelColorAlong(position, Lights[light * 4], Lights[light * 4 + 1], Lights[light * 4 + 2]);
}

// The frame's rows holding each light's part of its blocks' game light (render.LightBlocks): a byte a light by its
// place in the lights' block, four to an int, the first light's lowest, in lights.DrawnLight.PART_STEPS.
#define LUMINEL_PARTS_ROW 80
const float LUMINEL_PART_STEPS = 255.0;

// A light's part of its blocks' game light, 0 to 1 (api.Light.standInShare): 1 unless it is told to stand in, and
// already in its color, which a light standing in takes back out to give its blocks' light back at its own strength.
float luminelBlockPart(int light) {
    int word = light / 4;
    int bits = Frame[LUMINEL_PARTS_ROW + word / 4][word - word / 4 * 4];
    return float((bits >> (light - word * 4) * 8) & 255) / LUMINEL_PART_STEPS;
}

// The frame's rows holding each light's count (render.LightBlocks): 16 bits a light by its place in the lights' block,
// two to an int, the first light's lowest, in lights.DrawnLight.PART_STEPS.
#define LUMINEL_COUNTS_ROW 224

// Whether a light this frame counts as more than one. Each path's first loop over a pixel's lights is compiled once
// for each answer, so a frame with none runs it with every count folded to 1; the fallback loops read counts at run
// time, keeping the shader small.
bool luminelCounted() {
    return (Frame[1].z & LUMINEL_COUNTED) != 0;
}

// How many lights a light counts as, 1 and up (api.Light.countsAs): already in its color, and read only where one
// this frame counts as more than one (luminelCounted).
float luminelCountsAs(int light, bool counted) {
    if (!counted) {
        return 1.0;
    }
    int word = light / 2;
    int bits = Frame[LUMINEL_COUNTS_ROW + word / 4][word - word / 4 * 4];
    return float((bits >> (light - word * 2) * 16) & 65535) / LUMINEL_PART_STEPS;
}

// A light's part of its blocks' game light times its count (luminelCountsAs), so it takes out and recolors its
// blocks' light as that many copies would.
float luminelCountedPart(int light, float count) {
    return luminelBlockPart(light) * count;
}

// The frame's rows holding each light's stand-in box (render.LightBlocks): two ints a light by its place in the
// lights' block, its least and most block from the camera's block, ten bits an axis biased by 512, the least with
// LUMINEL_BOX_HELD where it has one.
#define LUMINEL_BOXES_ROW 96
#define LUMINEL_BOX_HELD 1073741824
const int LUMINEL_BOX_BIAS = 512;

// A light's stand-in box (api.Light.standInBox) as the frame holds it: its least corner's int, then its most's.
ivec2 luminelStandInBox(int light) {
    ivec4 row = Frame[LUMINEL_BOXES_ROW + light / 2];
    return light % 2 == 0 ? row.xy : row.zw;
}

// Whether a light has a stand-in box.
bool luminelHasStandInBox(int light) {
    return (luminelStandInBox(light).x & LUMINEL_BOX_HELD) != 0;
}

// The lesser of distanceSquared and the square distance from a place (luminelVolumePlace) to the light's stand-in box,
// whose blocks' light it recolors as from itself.
float luminelNearerBox(int light, vec3 place, float distanceSquared) {
    ivec2 box = luminelStandInBox(light);
    if ((box.x & LUMINEL_BOX_HELD) == 0) {
        return distanceSquared;
    }
    vec3 least = vec3(((ivec3(box.x) >> ivec3(0, 10, 20)) & 1023) - LUMINEL_BOX_BIAS);
    vec3 most = vec3(((ivec3(box.y) >> ivec3(0, 10, 20)) & 1023) - LUMINEL_BOX_BIAS) + 1.0;
    vec3 outside = max(max(least - place, place - most), 0.0);
    return min(distanceSquared, dot(outside, outside));
}

// The frame's rows holding the blocks each light standing in aboard a ship lies in (render.LightBlocks.writeSource), as
// the world would hold them where the ship shows them: an ivec4 a light by its place in the lights' block, the middles
// of the first and last giving light from the camera's block along the world's axes, 16 bits an axis signed in
// LUMINEL_SOURCE_STEPS, the first's x low in x, then its y, z and the last's x, y and z, then their brightest level, 0
// for none.
#define LUMINEL_SOURCES_ROW 256
const float LUMINEL_SOURCE_STEPS = 512.0;

// Whether a light this frame stands in aboard a ship.
bool luminelAboardSources() {
    return (Frame[1].z & LUMINEL_ABOARD_SOURCES) != 0;
}

// The brightest level of a light's blocks aboard a ship, 0 for none.
int luminelAboardLevel(int light) {
    return Frame[LUMINEL_SOURCES_ROW + light].w;
}

// The middles of the first and last of a light's blocks aboard a ship giving light, from the camera's block.
void luminelAboardEnds(int light, out vec3 first, out vec3 last) {
    ivec3 sourceWords = Frame[LUMINEL_SOURCES_ROW + light].xyz;
    ivec3 low = (sourceWords << 16) >> 16;
    ivec3 high = sourceWords >> 16;
    first = vec3(low.x, high.x, low.y) / LUMINEL_SOURCE_STEPS;
    last = vec3(high.y, low.z, high.z) / LUMINEL_SOURCE_STEPS;
}

// The frame's rows for the depth bins (render.DepthBins): their scale, then each bin's set of lights, then the set of
// the lights standing in. A set takes two rows.
#define LUMINEL_BINS_ROW 12
#define LUMINEL_SET_ROWS 2
#define LUMINEL_STANDING_IN_ROW 77

// Lights a word of a set holds, a bit a light by its place in the lights' block: MAX_LIGHTS, 256, take eight, two
// rows of the frame's block.
const int LUMINEL_WORD_BITS = 32;

// Where a pixel's lights are read from, a word at a time: the texel of its tile's first word, x below 0 outside every
// listed light's rectangle, where only the lights reaching round the camera are found; and the frame's row the set its
// tile's lights are taken with starts at, below 0 for every light. Walked as
//   for (int word = from / LUMINEL_WORD_BITS; word < luminelWords(); word++)
//     for (int bits = luminelWordFrom(at, word, from); bits != 0; bits &= bits - 1)
//       light = word * LUMINEL_WORD_BITS + luminelLowestBit(bits)
// its lights come in the order of the lights' block, from the light `from` on.
struct LuminelLightWords {
    ivec2 tile;
    int taken;
};

// How many words of 32 the frame's lights take.
int luminelWords() {
    return (Frame[0].z + LUMINEL_WORD_BITS - 1) / LUMINEL_WORD_BITS;
}

// A word, from 0, of the set of the first `count` lights of the lights' block.
int luminelFirstLights(int count, int word) {
    int inWord = clamp(count - word * LUMINEL_WORD_BITS, 0, LUMINEL_WORD_BITS);
    if (inWord == LUMINEL_WORD_BITS) {
        return -1;
    }
    return (1 << inWord) - 1;
}

// Where a view-space position's lights are read from by its tile, taken with the set the frame's block holds from row
// `taken` on, or with every light for below 0.
LuminelLightWords luminelTileWords(vec3 position, int taken) {
    ivec2 tile = ivec2(-1);
    if (luminelInSlopes(position, intBitsToFloat(Frame[9]))) {
        tile = luminelTileTexel(luminelTile(position, intBitsToFloat(Frame[8]), Frame[10].xy) * Frame[10].w);
    }
    return LuminelLightWords(tile, taken);
}

// A word, from 0, of a position's lights: those its tile holds (all reaching round the camera among them) that the set
// it is taken with holds too, the tile's texel read only where that set holds any of the word's lights.
int luminelLightWord(LuminelLightWords at, int word) {
    int taken = luminelFirstLights(Frame[0].z, word);
    if (at.taken >= 0) {
        taken = Frame[at.taken + word / 4][word - word / 4 * 4];
    }
    if (taken == 0) {
        return 0;
    }
    if (at.tile.x < 0) {
        return taken & luminelFirstLights(Frame[10].z, word);
    }
    return taken & luminelWordOf(texelFetch(TileSampler, ivec2(at.tile.x + word, at.tile.y), 0));
}

// A word of a position's lights, those before the light `from` left out.
int luminelWordFrom(LuminelLightWords at, int word, int from) {
    int bits = luminelLightWord(at, word);
    if (word == from / LUMINEL_WORD_BITS) {
        bits &= -1 << (from - word * LUMINEL_WORD_BITS);
    }
    return bits;
}

// Whether a position's lights hold any from the light `from` on.
bool luminelAnyLight(LuminelLightWords at, int from) {
    for (int word = from / LUMINEL_WORD_BITS; word < luminelWords(); word++) {
        if (luminelWordFrom(at, word, from) != 0) {
            return true;
        }
    }
    return false;
}

// A block's offset from the camera's block that the table of the blocks lights standing in lie in keys, x and z within
// LUMINEL_OWN_ACROSS either way and y within LUMINEL_OWN_UP_DOWN, and the multiplier its hash takes
// (render.OwnBlocks).
const int LUMINEL_OWN_ACROSS = 512;
const int LUMINEL_OWN_UP_DOWN = 256;
const uint LUMINEL_OWN_HASH = 0x9E3779B1u;
// A key's kinds: a light standing in lies in the block, and from LUMINEL_OWN_BEHIND on by the side (luminelSideBehind),
// lies in it behind a face before that side.
const int LUMINEL_OWN_LIES_IN = 1;
const int LUMINEL_OWN_BEHIND = 2;

// Whether the frame's table holds a block, by its offset from the camera's block, with a kind (render.OwnBlocks): a key
// of the block's offset and the kind, looked for from the slot its hash names on, slot by slot, until found, a slot is
// empty or as many slots are read as the longest key took. The table lies in the tiles' texture, a slot a texel, a row
// of LUMINEL_TILE_ROW slots, from the row in the frame's row 79.
bool luminelOwnBlock(ivec3 block, int kind) {
    int slots = Frame[79].z;
    ivec3 at = block + ivec3(LUMINEL_OWN_ACROSS, LUMINEL_OWN_UP_DOWN, LUMINEL_OWN_ACROSS);
    ivec3 keyed = ivec3(2 * LUMINEL_OWN_ACROSS, 2 * LUMINEL_OWN_UP_DOWN, 2 * LUMINEL_OWN_ACROSS);
    if (slots == 0 || any(lessThan(at, ivec3(0))) || any(greaterThanEqual(at, keyed))) {
        return false;
    }
    int key = (kind << 29) | (at.y << 20) | (at.z << 10) | at.x;
    uint mixed = uint(key) * LUMINEL_OWN_HASH;
    int slot = int(mixed ^ (mixed >> 16u)) & (slots - 1);
    for (int probe = 0; probe < Frame[79].w; probe++) {
        int word = luminelWordOf(texelFetch(TileSampler, ivec2(slot % LUMINEL_TILE_ROW,
            Frame[79].y + slot / LUMINEL_TILE_ROW), 0));
        if (word == key) {
            return true;
        }
        if (word == 0) {
            return false;
        }
        slot = (slot + 1) & (slots - 1);
    }
    return false;
}

// The depth bin a view-space position falls in (render.DepthBins.bin).
int luminelDepthBin(vec3 position) {
    vec2 scale = intBitsToFloat(Frame[LUMINEL_BINS_ROW].xy);
    return clamp(int(log2(1.0 + max(-position.z, 0.0) * scale.x) * scale.y), 0, Frame[LUMINEL_BINS_ROW].z);
}

// How many of a word's bits below bit `at` are set, as GLSL before 4.00 has no bitCount.
int luminelBitsBelow(int bits, int at) {
    int below = bits & ~(-1 << at);
    below -= below >> 1 & 0x55555555;
    below = (below & 0x33333333) + (below >> 2 & 0x33333333);
    below = (below + (below >> 4)) & 0x0F0F0F0F;
    below += below >> 8;
    return (below + (below >> 16)) & 63;
}

// The lights a pixel at a view-space position tries: those its tile and its depth's bin both hold, among them every
// light that can reach it; where its bin is cut into cells, those its tile's cell holds, a row of cells for each bin
// cut past the tiles' (render.TiledLights.cellsWord). A cell's words its bin's set leaves empty are never read.
LuminelLightWords luminelLightsAt(vec3 position) {
    int bin = luminelDepthBin(position);
    LuminelLightWords lights = luminelTileWords(position, LUMINEL_BINS_ROW + 1 + bin * LUMINEL_SET_ROWS);
    int cut = Frame[LUMINEL_BINS_ROW].w;
    lights.tile.y += (cut >> bin & 1) * (luminelBitsBelow(cut, bin) + 1) * Frame[10].y;
    return lights;
}

// How much a light's shadows count where the others' count so much, from its entry: wholly for a far light.
float luminelShadowsCount(int light, float others) {
    if ((Frame[1].z & LUMINEL_FAR_ENTRIES) == 0) {
        return others;
    }
    return max(others, intBitsToFloat(Shadows[light * SHADOW_ROWS + 1].w));
}

// How much of each channel of a light the blocks let reach a place, lit what the light gives it there: all without
// shadows, or where the mask (mayBeShadowed, luminelMayBeShadowed) says the light is seen whole; a light past the
// mask's may be shadowed. Glass on the way lets through its own color. Read for the light whole, its part
// (luminelBlockPart) taken out, so lights parting a block's light, each too faint alone, are shadowed as one, and with
// its count kept in, so a light counting as more is shadowed as one, not copy by copy.
vec3 seenPastBlocks(int light, LuminelVolumePlace at, int mayBeShadowed, vec3 lit) {
    if (Frame[1].y == 0 || light < LUMINEL_MASK_LIGHTS && ((mayBeShadowed >> light) & 1) == 0) {
        return vec3(1.0);
    }
    at.weight = luminelShadowsCount(light, at.weight);
    vec3 whole = lit / max(luminelBlockPart(light), 1.0 / LUMINEL_PART_STEPS);
    vec3 seen = luminelVolumeVisibility(at, whole, shadowOf(light));
#ifdef LUMINEL_SHIP_SHADOWS
    if ((Frame[1].z & LUMINEL_SHIP_ENTRIES) != 0) {
        seen *= shipVisibility(at, whole, Shadows[light * SHADOW_ROWS + 2].w);
    }
#endif
    return seen;
}

// A standing-in light's hue at a place, full in its brightest channel: its own, turned by any glass on the way, so
// the game light its blocks give past that glass, which passes it untinted, is recolored as the light shows there;
// seen what of white the light's volume lets reach the place (seenPastBlocks).
vec3 hueAt(int light, vec3 hue, vec3 seen) {
    if ((Frame[1].z & LUMINEL_VOLUMES_COLORED) == 0
        || (Shadows[light * SHADOW_ROWS + 2].x & LUMINEL_VOLUME_COLORED) == 0) {
        return hue;
    }
    vec3 turned = hue * seen;
    float brightest = max(max(turned.r, turned.g), turned.b);
    return brightest > LUMINEL_FAINTEST ? turned / brightest : hue;
}

// One light's color reaching a view-space position with no surface to face it, a particle's or the eye, dimmed by
// its shadows.
vec3 shadeAroundPastBlocks(int light, vec3 view, LuminelVolumePlace at, int mayBeShadowed, vec4 color) {
    vec3 lit = luminelShadeAround(view, Lights[light * 4], Lights[light * 4 + 1], color, Lights[light * 4 + 3]);
    if (max(max(lit.r, lit.g), lit.b) > 0.0) {
        lit *= seenPastBlocks(light, at, mayBeShadowed, lit);
    }
    return lit;
}

// The frame's rows for the lights' masks (render.LightBlocks): the set of the lights shining through one, then a row a
// light by its place in the lights' block: its image's up in view space, square to its aim, over the tangent of the
// half-angle its longer side covers (floats), then its slot in the masks' texture, six bits, the share let through past
// its edge, eight bits, and its width and height less one, eight bits each.
#define LUMINEL_MASKED_ROW 512
#define LUMINEL_MASKS_ROW 514

// The lights of a word shining through a mask, a bit a light; none without MASKS. Read once a word and not for each
// light, which cost 64 lights 6% more on an RTX 5090, masked or not.
int luminelMaskedWord(int word) {
#ifdef MASKS
    return Frame[LUMINEL_MASKED_ROW + word / 4][word - word / 4 * 4];
#else
    return 0;
#endif
}
