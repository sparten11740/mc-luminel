// Luminel's shadows, the same on every Minecraft version: how much of each light that asks for shadows reaches a lit
// surface past the blocks that stop light, read from the light's visibility volume (render.VisibilityVolumes), the
// share of the light seen from the middle of each block within its reach, which the CPU works out from the grid of
// blocks round the camera (render.OcclusionGrid) by marching a ray from each block to the light. A version's light
// shader imports it after luminel:lighting.glsl and defines luminelVolumeTexel, reading the volumes' texture as that
// version binds it, with linear filtering.
//
// Each light has an entry, a LuminelShadow, in a uniform block beside the lights': the least and the most corner of its
// clear box, the blocks round the light that all see the whole of it, as places like a pixel's, the first's w 1 while
// the light waits for its first volume (a light without shadows has a box holding every place, one waiting a box
// holding none); then where its volume's box lies, in blocks from the camera's block, ten bits an axis less
// LUMINEL_VOLUME_ORIGIN_BIAS; its size in cells, a byte an axis, with how many of its slices along z lie side by side
// in each row of its rectangle in the texture, in the top byte; and the rectangle's place in the texture, x and y in
// sixteen bits each. Each texel holds two neighbouring slices: red a cell's share where it lets light through and 0
// where it stops it, green 1 where it lets light through, and blue and alpha the same for the cell above it in z.
//
// Places are in blocks from the least corner of the block the camera is in, so that no float holds a coordinate far out
// in the world.
//
// A renderer drawing the shadows of Sable's ships gives a light a ship may shadow a second entry, a LuminelShipShadow,
// for its ship volume, worked out alike in the ship's frame from the ship's blocks in its plot: luminelShipVisibility
// reads it through the matrix the entry carries, which takes a place to the ship volume's cells by the ship's pose this
// frame, and the renderer multiplies it in.

// Four bytes of the volumes' texture at a place in texels, filtered between the four texels round it. A shader that
// defines it before this import says so with LUMINEL_VOLUME_TEXEL_DEFINED and is spared the declaration, as 1.21.1's
// must: Veil writes that tree's shaders out again, and fails on a function declared without its body.
#ifndef LUMINEL_VOLUME_TEXEL_DEFINED
vec4 luminelVolumeTexel(vec2 place);
#endif

// How far from the camera, in blocks, shadows start to fade out, and where they are gone: the grid holds every block
// within 48 blocks of the camera, so a volume sees the blocks between a surface nearer than that and its light.
const float LUMINEL_SHADOWS_FADE_FROM = 40.0;
const float LUMINEL_SHADOWS_GONE_AT = 48.0;
// The least a light must add to some channel for its volume to be read: less does not show on an 8-bit target.
const float LUMINEL_FAINTEST = 1.0 / 255.0;
// How far off a lit surface, along its normal, the volumes are read, in blocks: in the middle of the cell of air
// before a block's face, so that the cells beside it in that layer, and not the face's own block, are interpolated.
const float LUMINEL_VOLUME_LIFT = 0.5;
// What a volume's place from the camera's block is shifted by to fit ten bits an axis.
const int LUMINEL_VOLUME_ORIGIN_BIAS = 512;
// The least share of the cells round a place that must let light through for the place to count as in the open; a
// place among cells that all stop light, as a surface's normal awry can give, sees nothing.
const float LUMINEL_VOLUME_LEAST_OPEN = 1.0 / 64.0;

// A light's entry in the shadows' block, laid out by std140 in 48 bytes (render.VisibilityVolumes).
struct LuminelShadow {
    vec4 clearLeast;
    vec4 clearMost;
    ivec4 volume;
};

// A light's entry for the blocks of a ship that may shadow it, in a uniform block of its own laid out by std140 in 96
// bytes (render.VisibilityVolumes): three rows of the matrix taking a place, in blocks from the corner of the camera's
// block, to the cells of its ship volume, counted from the middle of the least; the least and the most corner of its
// clear box in those cells, the first's w 1 while a light aboard the ship waits for its first ship volume (and a box
// holding none); then the volume's size in cells, a byte an axis, with its slices a row in the top byte, and its
// rectangle's place in the texture, as a LuminelShadow has them.
struct LuminelShipShadow {
    vec4 toCellX;
    vec4 toCellY;
    vec4 toCellZ;
    vec4 clearLeast;
    vec4 clearMost;
    ivec4 volume;
};

// A pixel as the volumes see it: the place they are read at, in blocks from the corner of the camera's block, and how
// much its shadows count, 1 near the camera, fading to 0 by LUMINEL_SHADOWS_GONE_AT.
struct LuminelVolumePlace {
    vec3 place;
    float weight;
};

// A view-space position as a place in blocks from the corner of the camera's block: viewToWorld takes view space back
// to world positions relative to the camera, and cameraFraction is where in its block the camera is.
vec3 luminelGridPlace(vec3 view, mat4 viewToWorld, vec3 cameraFraction) {
    return (viewToWorld * vec4(view, 1.0)).xyz + cameraFraction;
}

// A pixel's place for the volumes, from its view-space position and normal, set up once for every light of its quad.
LuminelVolumePlace luminelVolumePlace(vec3 position, vec3 normal, mat4 viewToWorld, vec3 cameraFraction) {
    vec3 place = luminelGridPlace(position + normal * LUMINEL_VOLUME_LIFT, viewToWorld, cameraFraction);
    float weight = 1.0 - smoothstep(LUMINEL_SHADOWS_FADE_FROM, LUMINEL_SHADOWS_GONE_AT, length(position));
    return LuminelVolumePlace(place, weight);
}

// The share of a light seen at a place in its volume, given in cells counted from the middle of the volume's least
// cell, read between the eight cells round it, counting only those that let light through: sizeAndColumns its size
// in cells, a byte an axis, with its slices a row in the top byte, and rectangle its rectangle's place in the texture.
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

// How much of one light reaches a pixel past the blocks between, from 0 to 1, by its entry: lit is what luminelShade
// gave for it. All of it reaches for a light too faint to show, a pixel beyond the reach of shadows, or
// one whose place lies within the light's clear box, as every place does for a light without shadows; none of a light
// whose volume is not ready. Otherwise the volume is read between the eight cells round the pixel's place, counting
// only those that let light through, so a wall beside a lit floor does not darken it and the dark side of a wall takes
// nothing from the wall's own cells; shadows' edges come out soft over about a block.
float luminelVolumeVisibility(LuminelVolumePlace at, vec3 lit, LuminelShadow shadow) {
    if (at.weight <= 0.0 || max(max(lit.r, lit.g), lit.b) <= LUMINEL_FAINTEST
        || all(greaterThanEqual(at.place, shadow.clearLeast.xyz))
        && all(lessThanEqual(at.place, shadow.clearMost.xyz))) {
        return 1.0;
    }
    if (shadow.clearLeast.w > 0.5) {
        return 1.0 - at.weight;
    }
    ivec4 entry = shadow.volume;
    ivec3 origin = ((ivec3(entry.x) >> ivec3(0, 10, 20)) & 1023) - LUMINEL_VOLUME_ORIGIN_BIAS;
    return mix(1.0, luminelVolumeShare(at.place - vec3(origin) - 0.5, entry.y, entry.z), at.weight);
}

// How much of one light a ship's blocks let reach a pixel, from 0 to 1, by its ship entry, as luminelVolumeVisibility
// reads a light's volume in the world: the pixel's place taken into the ship volume's cells by the entry's matrix, so
// that the shadow lies on the ship where the ship is drawn this frame.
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
