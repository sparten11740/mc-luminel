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
// How far off a lit surface, along its normal, the volumes are read, in blocks: in the cell of air before the face, so
// its neighbours in that layer are interpolated and not the face's own block.
const float LUMINEL_VOLUME_LIFT = 0.5;
// What a volume's place from the camera's block is shifted by to fit ten bits an axis.
const int LUMINEL_VOLUME_ORIGIN_BIAS = 512;
// The bit of an entry's place set for a volume holding a colour a cell, its box holding glass.
const int LUMINEL_VOLUME_COLOURED = 1 << 30;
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
// less LUMINEL_VOLUME_ORIGIN_BIAS, and LUMINEL_VOLUME_COLOURED; y its size in cells, a byte an axis, and its slices a
// row in the top byte; z its rectangle's place in the texture, 16 bits an axis. A texel holds two slices along z: red
// a cell's share where it lets light through, else 0, green 1 where it does, blue and alpha the same for the next cell
// up. In a coloured volume a texel holds one cell: the share of each channel that reaches it, alpha 1 where it lets
// light through, which a block of glass does not.
struct LuminelShadow {
    vec4 clearLeast;
    vec4 clearMost;
    ivec4 volume;
};

// A light's ship entry, 96 bytes by std140, for the volume worked out alike from a ship's blocks in its plot: three
// rows of the matrix taking a place to the volume's cells, counted from the middle of the least, by the ship's pose
// this frame; its clear box in cells, the first's w 1 while a light aboard waits (and the box empty); volume.x the
// size and slices a row, volume.y the rectangle, as a LuminelShadow's.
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
    ivec4 bytes = ivec4(luminelMaskTexel(corner + inLayer * LUMINEL_MASK_SIZE.xz + block.xz) * 255.0 + 0.5);
    return (bytes.r | bytes.g << 8 | bytes.b << 16 | bytes.a << 24) | ~mask.w;
}

// The share of a light seen at a cell of its volume, counted from the middle of the least, read between the eight
// cells round it, counting only those letting light through; sizeAndColumns and rectangle as an entry has them.
float luminelVolumeShare(vec3 cell, int sizeAndColumns, int rectangle) {
    ivec3 size = (ivec3(sizeAndColumns) >> ivec3(0, 8, 16)) & 255;
    int columns = (sizeAndColumns >> 24) & 255;
    vec3 inside = clamp(cell, vec3(0.0), vec3(size - 1));
    vec2 corner = vec2(float(rectangle & 0xFFFF), float((rectangle >> 16) & 0xFFFF));
    int slice = int(inside.z);
    vec2 sliceCorner = corner + vec2(float(slice % columns * size.x), float(slice / columns * size.y));
    vec4 pair = luminelVolumeTexel(sliceCorner + inside.xy + 0.5);
    float up = inside.z - float(slice);
    float open = mix(pair.g, pair.a, up);
    return open > LUMINEL_VOLUME_LEAST_OPEN ? mix(pair.r, pair.b, up) / open : 0.0;
}

// luminelVolumeShare for a coloured volume: the share of each channel, read from two slices, a texel a cell.
vec3 luminelVolumeColour(vec3 cell, int sizeAndColumns, int rectangle) {
    ivec3 size = (ivec3(sizeAndColumns) >> ivec3(0, 8, 16)) & 255;
    int columns = (sizeAndColumns >> 24) & 255;
    vec3 inside = clamp(cell, vec3(0.0), vec3(size - 1));
    vec2 corner = vec2(float(rectangle & 0xFFFF), float((rectangle >> 16) & 0xFFFF));
    int slice = int(inside.z);
    int above = min(slice + 1, size.z - 1);
    vec2 sliceCorner = corner + vec2(float(slice % columns * size.x), float(slice / columns * size.y));
    vec2 aboveCorner = corner + vec2(float(above % columns * size.x), float(above / columns * size.y));
    vec4 both = mix(luminelVolumeTexel(sliceCorner + inside.xy + 0.5), luminelVolumeTexel(aboveCorner + inside.xy
        + 0.5), inside.z - float(slice));
    return both.a > LUMINEL_VOLUME_LEAST_OPEN ? both.rgb / both.a : vec3(0.0);
}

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
    vec3 seen = (entry.x & LUMINEL_VOLUME_COLOURED) != 0 ? luminelVolumeColour(cell, entry.y, entry.z)
        : vec3(luminelVolumeShare(cell, entry.y, entry.z));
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
    return mix(1.0, luminelVolumeShare(cell, ship.volume.x, ship.volume.y), at.weight);
}
