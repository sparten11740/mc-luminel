// The game's light round the camera as a grid (render.GameLightGrid), the same on every version: where a block's byte
// lies and what it says. Imported once luminelGameLightGridTexel is defined, and luminelGameLightWithoutTexel with
// LUMINEL_LIGHT_WITHOUT (light_inputs.glsl): not declared here, as Veil fails on a function declared without its body.
//
// The grid holds 128 blocks a side round the camera, reused as a torus, a block found by its world coordinates modulo
// 128: each 16-block section is a 64 by 16 texel rectangle, sections along x side by side and down the texture by z,
// then y; a rectangle's row is one y layer of 16 z rows of 16 x blocks, four a texel, least x in red. A block's byte
// is block light * 16 + sky light, 0 for neither or not read yet.

// The grid's edge in blocks, and a section's.
const int LUMINEL_GAME_LIGHT_WINDOW = 128;
const int LUMINEL_GAME_LIGHT_SECTION = 16;
// A section's rectangle's width in texels: 16 rows of 16 blocks, four a texel.
const int LUMINEL_GAME_LIGHT_SECTION_TEXELS = 64;
// From how far from the camera, in blocks, the grid's light gives way to the light where a surface's light hangs, and
// where it is gone: the grid holds every block within 48.
const float LUMINEL_GAME_LIGHT_FADE_FROM = 40.0;
const float LUMINEL_GAME_LIGHT_GONE_AT = 48.0;
// Within how far of the camera, in blocks, a surface takes the grid's light alone whatever light a light hangs in: a
// block short of where it fades, against the floats' rounding (render.LightBlocks.ONCE_WITHIN).
const float LUMINEL_SURFACE_ONCE_WITHIN = 39.0;

// Where a block's byte lies in the grid's texture: x y its texel, z which of its four bytes.
ivec3 luminelGameLightPlace(ivec3 block) {
    ivec3 inWindow = block & (LUMINEL_GAME_LIGHT_WINDOW - 1);
    ivec3 section = inWindow / LUMINEL_GAME_LIGHT_SECTION;
    ivec3 within = inWindow - section * LUMINEL_GAME_LIGHT_SECTION;
    int sections = LUMINEL_GAME_LIGHT_WINDOW / LUMINEL_GAME_LIGHT_SECTION;
    return ivec3(section.x * LUMINEL_GAME_LIGHT_SECTION_TEXELS + within.z * 4 + within.x / 4,
        (section.z * sections + section.y) * LUMINEL_GAME_LIGHT_SECTION + within.y, within.x - within.x / 4 * 4);
}

// One of a texel's four bytes, 0 to 255.
float luminelGameLightLane(vec4 bytes, int lane) {
    float value = lane == 0 ? bytes.r : lane == 1 ? bytes.g : lane == 2 ? bytes.b : bytes.a;
    return floor(value * 255.0 + 0.5);
}

float luminelGameLightByte(ivec3 block) {
    ivec3 place = luminelGameLightPlace(block);
    return luminelGameLightLane(luminelGameLightGridTexel(place.xy), place.z);
}

// A texel of the grid's texture, or of the second grid's, the game's light without the blocks lights stand in for,
// where without and the shader reads one (LUMINEL_LIGHT_WITHOUT).
vec4 luminelGridTexel(ivec2 texel, bool without) {
#ifdef LUMINEL_LIGHT_WITHOUT
    if (without) {
        return luminelGameLightWithoutTexel(texel);
    }
#endif
    return luminelGameLightGridTexel(texel);
}

// The bytes of three blocks in a row, from middle - step to middle + step, of the second grid where without
// (luminelGridTexel): each texel read once, as a row along x lies in one texel or two, or every block's with
// everyTexel, as the play tests hold it.
vec3 luminelGameLightRow(ivec3 middle, ivec3 step, bool without, bool everyTexel) {
    ivec3 least = luminelGameLightPlace(middle - step);
    ivec3 centre = luminelGameLightPlace(middle);
    ivec3 most = luminelGameLightPlace(middle + step);
    vec4 centreBytes = luminelGridTexel(centre.xy, without);
    vec4 leastBytes = centreBytes;
    if (everyTexel || any(notEqual(least.xy, centre.xy))) {
        leastBytes = luminelGridTexel(least.xy, without);
    }
    vec4 mostBytes = centreBytes;
    if (everyTexel || any(notEqual(most.xy, centre.xy))) {
        mostBytes = luminelGridTexel(most.xy, without);
    }
    return vec3(luminelGameLightLane(leastBytes, least.z), luminelGameLightLane(centreBytes, centre.z),
        luminelGameLightLane(mostBytes, most.z));
}

// A place in the grid's blocks, kept positive: place from the camera's block along the world's axes, as
// luminelGridPlace gives it, cameraInGrid that block modulo the grid's edge.
vec3 luminelInGrid(vec3 place, vec3 cameraInGrid) {
    return place + cameraInGrid + float(LUMINEL_GAME_LIGHT_WINDOW * 4);
}

// A block's byte as its block and sky light levels.
vec2 luminelGameLightLevels(float code) {
    float blockLevel = floor(code / 16.0);
    return vec2(blockLevel, code - blockLevel * 16.0);
}

// How much the grid's light counts at a view-space position: 1 near the camera, 0 by LUMINEL_GAME_LIGHT_GONE_AT.
float luminelGameLightNear(vec3 viewPosition) {
    return 1.0 - smoothstep(LUMINEL_GAME_LIGHT_FADE_FROM, LUMINEL_GAME_LIGHT_GONE_AT, length(viewPosition));
}
