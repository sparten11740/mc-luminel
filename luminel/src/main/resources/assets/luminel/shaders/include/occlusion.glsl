// Luminel's shadows, the same on every version: how much of each light with shadows reaches a surface past the blocks
// that stop light, read from its visibility volume (render.VisibilityVolumes), the share of the light seen from each
// block within its reach. Imported once luminelVolumeTexel is defined: not declared here, as Veil fails on a function
// declared without its body. Places are in blocks from the least corner of the camera's block, so no float holds a
// coordinate far out in the world.

// From how far from the camera, in blocks, shadows fade out, and where they are gone: the grid holds every block
// within 48.
const float LUMINEL_SHADOWS_FADE_FROM = 40.0;
const float LUMINEL_SHADOWS_GONE_AT = 48.0;
// The least a light must add to some channel for its volume to be read: less does not show on an 8-bit target.
const float LUMINEL_FAINTEST = 1.0 / 255.0;
// How far off a lit surface, along its normal, the volumes and the game's light are read, in blocks: in the cell of air
// before the face, so its neighbors in that layer are interpolated and not the face's own block; a 64th short of half a
// block, so a place off a face at a whole block, or off a half block's top, lies a little within a cell and never on
// the edge between two, where rounding would choose either.
const float LUMINEL_VOLUME_LIFT = 0.5 - 1.0 / 64.0;
// What a volume's place from the camera's block is shifted by to fit ten bits an axis.
const int LUMINEL_VOLUME_ORIGIN_BIAS = 512;
// The bit of an entry's place set for a volume holding a color a cell, its box holding glass, and the one set for a
// partial volume, its box holding blocks filled in part (the sign bit), read only by a shader defining
// PARTIAL_VOLUMES (render.ShaderContract), which a frame drawing such a volume is drawn with; without it, such a volume
// reads its part-filled cells weighed by how open they are, but from any place round them.
const int LUMINEL_VOLUME_COLORED = 1 << 30;
const int LUMINEL_VOLUME_PARTIAL = -2147483647 - 1;
// The least share of the cells round a place that must let light through for it to count as open; a place among
// solid cells, as an awry normal can give, sees nothing.
const float LUMINEL_VOLUME_LEAST_OPEN = 1.0 / 64.0;

// The mask's window in blocks, its layers along y a row of its rectangle, and its lights (render.ShadowMask).
const ivec3 LUMINEL_MASK_SIZE = ivec3(64, 32, 64);
const int LUMINEL_MASK_COLUMNS = 8;
const int LUMINEL_MASK_LIGHTS = 32;

// A light's entry, 48 bytes by std140 (render.VisibilityVolumes): its clear box's least and most corners, as places,
// where every block sees the whole light (every place for a light without shadows), the first's w 1 while it waits
// for its first volume (and the box empty); volume.x the volume's place from the camera's block, ten bits an axis
// less LUMINEL_VOLUME_ORIGIN_BIAS, LUMINEL_VOLUME_COLORED and LUMINEL_VOLUME_PARTIAL; y its size in cells, a byte an
// axis, and its slices a row in the top byte; z its rectangle's place in the texture, 16 bits an axis. A texel holds
// two slices along z: red a cell's share where it lets light through, else 0, green 1 where it does, blue and alpha the
// same for the next cell up. In a colored volume a texel holds one cell: the share of each channel that reaches it,
// alpha 1 where it lets light through, which a block of glass does not. A partial cell's green or alpha is how much of
// it is open, its share times that. A partial volume's rectangle holds a second layer, a texel a cell, the neighbors
// it reaches, a bit each from red's lowest (luminelReaches), and where a block wraps its shape a third, each such
// cell's shares on its sides (luminelSideShare), every byte whole for any other; there a colored cell holds its tint
// alone. The most corner's w is 1 for a far light (light_blocks.glsl's luminelShadowsCount).
struct LuminelShadow {
    vec4 clearLeast;
    vec4 clearMost;
    ivec4 volume;
};

// A light's ship entry, 96 bytes by std140, for the volume worked out alike from a ship's blocks in its plot: three
// rows of the matrix taking a place to the volume's cells, counted from the middle of the least, by the ship's pose
// this frame; its clear box in cells, the first's w 1 while a light aboard waits (and the box empty); volume.x the
// size and slices a row, volume.y the rectangle, as a LuminelShadow's, volume.z 1 for a partial volume.
struct LuminelShipShadow {
    vec4 toCellX;
    vec4 toCellY;
    vec4 toCellZ;
    vec4 clearLeast;
    vec4 clearMost;
    ivec4 volume;
};

// A pixel as the volumes see it: its place, and how much its shadows count, 1 near the camera to 0 by
// LUMINEL_SHADOWS_GONE_AT.
struct LuminelVolumePlace {
    vec3 place;
    float weight;
};

// A view-space position as a place; cameraFraction is where in its block the camera is.
vec3 luminelGridPlace(vec3 view, mat4 viewToWorld, vec3 cameraFraction) {
    return (viewToWorld * vec4(view, 1.0)).xyz + cameraFraction;
}

// A pixel's place for the volumes, set up once for every light of its quad.
LuminelVolumePlace luminelVolumePlace(vec3 position, vec3 normal, mat4 viewToWorld, vec3 cameraFraction) {
    vec3 place = luminelGridPlace(position + normal * LUMINEL_VOLUME_LIFT, viewToWorld, cameraFraction);
    float weight = 1.0 - smoothstep(LUMINEL_SHADOWS_FADE_FROM, LUMINEL_SHADOWS_GONE_AT, length(position));
    return LuminelVolumePlace(place, weight);
}

// The first lights of the lights' block that may be shadowed at a pixel's place, a bit each by their places there,
// from the mask, a texel a block: a light whose bit is clear is seen whole, its entry and volume unread. mask is the
// window's least block from the camera's block and the lights whose bits hold good, rectangle its place in the
// volumes' texture; any other light, and any at a place outside the window, may be shadowed.
int luminelMayBeShadowed(LuminelVolumePlace at, ivec4 mask, int rectangle) {
    ivec3 block = ivec3(floor(at.place)) - mask.xyz;
    if (mask.w == 0 || any(lessThan(block, ivec3(0))) || any(greaterThanEqual(block, LUMINEL_MASK_SIZE))) {
        return -1;
    }
    ivec2 inLayer = ivec2(block.y % LUMINEL_MASK_COLUMNS, block.y / LUMINEL_MASK_COLUMNS);
    ivec2 corner = ivec2(rectangle & 0xFFFF, (rectangle >> 16) & 0xFFFF);
    ivec4 bytes = ivec4(luminelVolumeTexelAt(corner + inLayer * LUMINEL_MASK_SIZE.xz + block.xz) * 255.0 + 0.5);
    return (bytes.r | bytes.g << 8 | bytes.b << 16 | bytes.a << 24) | ~mask.w;
}

// The first layer's filtered read at a cell, counted from the middle of the least: what each channel of the eight cells
// round it gives, then how open they are, by the filter's weights; one texel of two slices, or two in a colored
// volume, a texel a cell; sizeAndColumns and rectangle as an entry has them.
vec4 luminelVolumeFiltered(vec3 cell, int sizeAndColumns, int rectangle, bool colored) {
    ivec3 size = (ivec3(sizeAndColumns) >> ivec3(0, 8, 16)) & 255;
    int columns = (sizeAndColumns >> 24) & 255;
    vec3 inside = clamp(cell, vec3(0.0), vec3(size - 1));
    vec2 corner = vec2(float(rectangle & 0xFFFF), float((rectangle >> 16) & 0xFFFF));
    int slice = int(inside.z);
    float up = inside.z - float(slice);
    vec2 sliceCorner = corner + vec2(float(slice % columns * size.x), float(slice / columns * size.y));
    vec4 pair = luminelVolumeTexel(sliceCorner + inside.xy + 0.5);
    if (colored) {
        int above = min(slice + 1, size.z - 1);
        vec2 aboveCorner = corner + vec2(float(above % columns * size.x), float(above / columns * size.y));
        return mix(pair, luminelVolumeTexel(aboveCorner + inside.xy + 0.5), up);
    }
    return vec4(vec3(mix(pair.r, pair.b, up)), mix(pair.g, pair.a, up));
}

// The share of a light seen at a cell of its volume, counted from the middle of the least, read between the eight
// cells round it, counting only those letting light through; sizeAndColumns and rectangle as an entry has them.
float luminelVolumeShare(vec3 cell, int sizeAndColumns, int rectangle) {
    vec4 read = luminelVolumeFiltered(cell, sizeAndColumns, rectangle, false);
    return read.a > LUMINEL_VOLUME_LEAST_OPEN ? read.r / read.a : 0.0;
}

// luminelVolumeShare for a colored volume: the share of each channel, read from two slices, a texel a cell.
vec3 luminelVolumeColor(vec3 cell, int sizeAndColumns, int rectangle) {
    vec4 read = luminelVolumeFiltered(cell, sizeAndColumns, rectangle, true);
    return read.a > LUMINEL_VOLUME_LEAST_OPEN ? read.rgb / read.a : vec3(0.0);
}

#ifdef PARTIAL_VOLUMES
// A cell's texel in one layer of a volume's rectangle, layer rows apart, the cell held within the volume.
ivec2 luminelVolumeCellTexel(ivec3 cell, ivec3 size, int columns, ivec2 corner, int layer) {
    ivec3 held = min(cell, size - 1);
    return corner + ivec2(held.z % columns * size.x, held.z / columns * size.y + layer) + held.xy;
}

// A cube of eight cells as bits among a cell and its 26 neighbors, numbered x fastest, the cube at the first of them;
// shifted by its least cell's number for any other.
const int LUMINEL_EIGHT_CELLS = 13851;

// Whether a cell's mask of the neighbors it reaches (render.VisibilityVolume.pairMask) holds the one a step along
// each axis away, x fastest, the cell itself left out of the count.
bool luminelReaches(int mask, ivec3 step) {
    int number = (step.x + 1) + 3 * (step.y + 1) + 9 * (step.z + 1);
    return ((mask >> (number - int(number > 13))) & 1) != 0;
}

#ifdef WRAPPING_VOLUMES
// A cell mask's bit past its 26 neighbors': a cell round this one, or this one, wraps its shape, as round a
// lectern's post, and keeps its share for each side in a third layer (render.VisibilityVolume.WRAPPING_NEAR).
const int LUMINEL_WRAPPING_NEAR = 1 << 26;
// Where a cell mask's last bits begin: which cell round it, or itself, wraps its shape, by its step from it numbered x
// fastest (13 for itself), or LUMINEL_WRAPPING_MANY where two or more do (render.VisibilityVolume.WRAPPING_SHIFT).
const int LUMINEL_WRAPPING_SHIFT = 27;
const int LUMINEL_WRAPPING_MANY = 31;
// A third layer's byte at or past which a cell keeps no share for each side, all four whole: its one share is read.
const float LUMINEL_SIDES_WHOLE = 1.0 - 0.5 / 255.0;
// How far from a wrapping cell's middle along x and z together, in cells, a place reads its sides alone; nearer, the
// sides' mean takes over, so the read goes on smoothly over the middle.
const float LUMINEL_SIDES_FADE = 0.25;

// A wrapping cell's share at a place so far from its middle along x and z, in cells, from its shares on the less and
// more x and z sides: each axis's side the place lies on, weighed by how far it lies along it, toward the four's mean
// within LUMINEL_SIDES_FADE of the middle.
float luminelSideShare(vec4 sides, vec2 away) {
    float alongX = mix(sides.y, sides.x, float(away.x < 0.0));
    float alongZ = mix(sides.w, sides.z, float(away.y < 0.0));
    float apart = abs(away.x) + abs(away.y);
    float blend = (abs(away.x) * alongX + abs(away.y) * alongZ) / max(apart, 1e-6);
    return mix(dot(sides, vec4(0.25)), blend, min(apart / LUMINEL_SIDES_FADE, 1.0));
}


// What one wrapping cell among the eight round a place, a step from the least, adds to the read of a partial volume
// once read by the side the place lies on (luminelSideShare) instead of by its first layer: its side's share times how
// open it is, or in a colored volume times its tint, less what its first layer gave; nothing for a cell its sides
// leave whole or the place's own cell does not reach.
vec3 luminelSideCorrection(vec3 at, ivec3 least, ivec3 step, ivec3 own, int mask, ivec3 size, int columns,
    ivec2 corner, bool colored) {
    ivec3 near = min(least + step, size - 1);
    int layerRows = (size.z + columns - 1) / columns * size.y;
    vec4 sides = luminelVolumeTexelAt(luminelVolumeCellTexel(near, size, columns, corner, 2 * layerRows));
    ivec3 away = least + step - own;
    if (!any(lessThan(sides, vec4(LUMINEL_SIDES_WHOLE))) || away != ivec3(0) && !luminelReaches(mask, away)) {
        return vec3(0.0);
    }
    vec3 past = at - vec3(least) - 0.5;
    vec2 tent = mix(1.0 - past.xy, past.xy, vec2(step.xy));
    float weight = tent.x * tent.y * mix(1.0 - past.z, past.z, float(step.z));
    float side = luminelSideShare(sides, at.xz - vec2(near.xz) - 0.5);
    ivec3 texel = least + ivec3(step.xy, step.z * int(colored));
    vec4 first = luminelVolumeTexelAt(luminelVolumeCellTexel(texel, size, columns, corner, 0));
    vec3 given = vec3(mix(first.r, first.b, float(step.z)));
    vec3 bySide = vec3(side * mix(first.g, first.a, float(step.z)));
    if (colored) {
        given = first.rgb;
        bySide = side * first.rgb;
    }
    return weight * (bySide - given);
}

// What the wrapping cells among the eight round a place, counted from the middle of the least, add to the read of a
// partial volume (luminelSideCorrection): the one the own cell's mask names, if among them, or each of the eight where
// it names many, one body for both, its count read from the mask so the loop stays one copy.
vec3 luminelSidesCorrection(vec3 at, ivec3 least, ivec3 own, int mask, ivec3 size, int columns, ivec2 corner,
    bool colored) {
    int named = (mask >> LUMINEL_WRAPPING_SHIFT) & 31;
    ivec3 one = own + ivec3(named % 3, (named / 3) % 3, named / 9) - 1 - least;
    int count = 1;
    if (named == LUMINEL_WRAPPING_MANY) {
        count = 8;
    } else if (any(lessThan(one, ivec3(0))) || any(greaterThan(one, ivec3(1)))) {
        count = 0;
    }
    vec3 change = vec3(0.0);
    for (int which = 0; which < count; which++) {
        ivec3 step = one;
        if (count == 8) {
            step = ivec3(which & 1, (which >> 1) & 1, which >> 2);
        }
        change += luminelSideCorrection(at, least, step, own, mask, size, columns, corner, colored);
    }
    return change;
}
#endif

// The eight cells round a place in a partial volume, counted from the middle of the least, read apart: what each
// channel of those its own cell reaches gives by the filter's weights, then how open they are.
vec4 luminelVolumeApart(vec3 at, ivec3 least, ivec3 own, int mask, ivec3 size, int columns, ivec2 corner,
    bool colored) {
    vec3 past = at - vec3(least) - 0.5;
    vec3 seen = vec3(0.0);
    float open = 0.0;
    for (int across = 0; across < 4; across++) {
        ivec3 step = ivec3(across & 1, across >> 1, 0);
        vec2 tent = mix(1.0 - past.xy, past.xy, vec2(step.xy));
        vec4 lower = luminelVolumeTexelAt(luminelVolumeCellTexel(least + step, size, columns, corner, 0));
        vec4 upper = lower;
        if (colored) {
            upper = luminelVolumeTexelAt(luminelVolumeCellTexel(least + step + ivec3(0, 0, 1), size, columns, corner,
                0));
        }
        for (int up = 0; up < 2; up++) {
            vec3 share = vec3(lower.r);
            float openness = lower.g;
            if (up == 1) {
                share = vec3(lower.b);
                openness = lower.a;
            }
            if (colored) {
                share = lower.rgb;
                openness = lower.a;
            }
            if (colored && up == 1) {
                share = upper.rgb;
                openness = upper.a;
            }
            ivec3 away = least + step + ivec3(0, 0, up) - own;
            float weight = tent.x * tent.y * mix(1.0 - past.z, past.z, float(up));
            if (away != ivec3(0) && !luminelReaches(mask, away)) {
                weight = 0.0;
            }
            seen += weight * share;
            open += weight * openness;
        }
    }
    return vec4(seen, open);
}

// The share of each channel of a light at a cell of a partial volume, counted from the middle of the least: where the
// place's own cell reaches every other of the eight round it, the first layer's filtered read; elsewhere the eight by
// the same weights, from four texels of two slices (eight in a colored volume), counting only those the own cell
// reaches, so no place under a slab or a trapdoor or past a door's plate reads the open part beyond it; a cell letting
// no light in reaches all; near a cell wrapping its shape, either read with that cell's share taken by the side the
// place lies on (luminelSidesCorrection); sizeAndColumns and rectangle as an entry has them, colored for a volume
// holding a color a cell.
vec3 luminelVolumePartial(vec3 cell, int sizeAndColumns, int rectangle, bool colored) {
    ivec3 size = (ivec3(sizeAndColumns) >> ivec3(0, 8, 16)) & 255;
    int columns = (sizeAndColumns >> 24) & 255;
    ivec2 corner = ivec2(rectangle & 0xFFFF, (rectangle >> 16) & 0xFFFF);
    vec3 at = clamp(cell, vec3(0.0), vec3(size - 1)) + 0.5;
    ivec3 least = ivec3(floor(at - 0.5));
    ivec3 own = min(ivec3(floor(at)), size - 1);
    int layerRows = (size.z + columns - 1) / columns * size.y;
    ivec4 bytes = ivec4(luminelVolumeTexelAt(luminelVolumeCellTexel(own, size, columns, corner, layerRows)) * 255.0
        + 0.5);
    int mask = bytes.r | (bytes.g << 8) | (bytes.b << 16) | (bytes.a << 24);
    ivec3 from = least - own + 1;
    int eight = LUMINEL_EIGHT_CELLS << (from.x + 3 * from.y + 9 * from.z);
    int others = (eight & 0x1FFF) | ((eight >> 14) << 13);
    bool reachesAll = (mask & others) == others;
    vec4 read = vec4(0.0);
    if (reachesAll) {
        read = luminelVolumeFiltered(cell, sizeAndColumns, rectangle, colored);
    } else {
        read = luminelVolumeApart(at, least, own, mask, size, columns, corner, colored);
    }
#ifdef WRAPPING_VOLUMES
    if ((mask & LUMINEL_WRAPPING_NEAR) != 0) {
        read.rgb += luminelSidesCorrection(at, least, own, mask, size, columns, corner, colored);
    }
#endif
    return read.a > LUMINEL_VOLUME_LEAST_OPEN ? read.rgb / read.a : vec3(0.0);
}
#endif

// How much of each channel of one light reaches a pixel past the blocks, 0 to 1, lit what luminelShade gave: all of a
// light too faint to show, past shadows' reach or inside its clear box; none while its volume is not ready; through
// glass, what the glass lets through. Counting only open cells, a wall beside a lit floor does not darken it; shadows'
// edges come out soft over about a block.
vec3 luminelVolumeVisibility(LuminelVolumePlace at, vec3 lit, LuminelShadow shadow) {
    if (at.weight <= 0.0 || max(max(lit.r, lit.g), lit.b) <= LUMINEL_FAINTEST
        || all(greaterThanEqual(at.place, shadow.clearLeast.xyz))
        && all(lessThanEqual(at.place, shadow.clearMost.xyz))) {
        return vec3(1.0);
    }
    if (shadow.clearLeast.w > 0.5) {
        return vec3(1.0 - at.weight);
    }
    ivec4 entry = shadow.volume;
    ivec3 origin = ((ivec3(entry.x) >> ivec3(0, 10, 20)) & 1023) - LUMINEL_VOLUME_ORIGIN_BIAS;
    vec3 cell = at.place - vec3(origin) - 0.5;
    bool colored = (entry.x & LUMINEL_VOLUME_COLORED) != 0;
#ifdef PARTIAL_VOLUMES
    if ((entry.x & LUMINEL_VOLUME_PARTIAL) != 0) {
        return mix(vec3(1.0), luminelVolumePartial(cell, entry.y, entry.z, colored), at.weight);
    }
#endif
    vec3 seen = vec3(0.0);
    if (colored) {
        seen = luminelVolumeColor(cell, entry.y, entry.z);
    } else {
        seen = vec3(luminelVolumeShare(cell, entry.y, entry.z));
    }
    return mix(vec3(1.0), seen, at.weight);
}

// luminelVolumeVisibility for a ship entry: the place taken into the ship volume's cells by the entry's matrix, so the
// shadow lies where the ship is drawn this frame.
float luminelShipVisibility(LuminelVolumePlace at, vec3 lit, LuminelShipShadow ship) {
    if (at.weight <= 0.0 || max(max(lit.r, lit.g), lit.b) <= LUMINEL_FAINTEST) {
        return 1.0;
    }
    vec4 place = vec4(at.place, 1.0);
    vec3 cell = vec3(dot(ship.toCellX, place), dot(ship.toCellY, place), dot(ship.toCellZ, place));
    if (all(greaterThanEqual(cell, ship.clearLeast.xyz)) && all(lessThanEqual(cell, ship.clearMost.xyz))) {
        return 1.0;
    }
    if (ship.clearLeast.w > 0.5) {
        return 1.0 - at.weight;
    }
#ifdef PARTIAL_VOLUMES
    if (ship.volume.z != 0) {
        return mix(1.0, luminelVolumePartial(cell, ship.volume.x, ship.volume.y, false).r, at.weight);
    }
#endif
    return mix(1.0, luminelVolumeShare(cell, ship.volume.x, ship.volume.y), at.weight);
}
