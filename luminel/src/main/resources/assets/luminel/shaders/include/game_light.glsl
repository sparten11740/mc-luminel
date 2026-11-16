// The game's own light on a lit pixel's surface, the same on every Minecraft version, for taking it out of what the
// surface shows (luminelSurface in luminel:lighting.glsl): the block light and sky light round the camera, a byte a
// block (render.GameLightGrid), read in the layer of air before the pixel's face and blended over the face as the
// game's smooth lighting blends it, through the game's lightmap. A version's light shader imports it after
// luminel:lighting.glsl and defines luminelGameLightGridTexel and luminelLightmapColour, reading the grid's texture and
// the lightmap as that version binds them and as its game reads its lightmap.
//
// The grid's texture holds 128 blocks a side round the camera, reused round like a torus, so a block's texel is found
// from its world coordinates modulo 128: each section of 16 blocks a side is a rectangle of 64 by 16 texels, its
// sections side by side along x and by z, then y, down; each row of a rectangle one of the section's 16 layers along
// y, holding its 16 rows along z of 16 blocks along x, four blocks a texel, the least x in red. A block's byte is its
// block light times 16 plus its sky light, 0 for a block giving neither or not read yet.

// One texel of the game light grid's texture, its four bytes from 0 to 1; and the colour of the game's lightmap at a
// block and a sky light level, each from 0 to 15 and between, as the game reads it for a corner of a face. A shader
// that defines both before this import says so with LUMINEL_GAME_LIGHT_READERS_DEFINED and is spared the
// declarations, as 1.21.1's must: Veil writes that tree's shaders out again, and fails on a function declared without
// its body.
#ifndef LUMINEL_GAME_LIGHT_READERS_DEFINED
vec4 luminelGameLightGridTexel(ivec2 texel);
vec3 luminelLightmapColour(vec2 levels);
#endif

// The grid's edge in blocks, and a section's.
const int LUMINEL_GAME_LIGHT_WINDOW = 128;
const int LUMINEL_GAME_LIGHT_SECTION = 16;
// A section's rectangle in the grid's texture, across in texels: a row of its 16 rows of 16 blocks, four a texel.
const int LUMINEL_GAME_LIGHT_SECTION_TEXELS = 64;
// How far off a lit surface, along its normal, the grid is read, in blocks: in the middle of the block of air before
// its face, the block the game lights the face by.
const float LUMINEL_GAME_LIGHT_LIFT = 0.5;
// How far from the camera, in blocks, the grid's light starts to give way to the game's light where a surface's
// light hangs, and where it has given way: the grid holds every block within 48 blocks of the camera.
const float LUMINEL_GAME_LIGHT_FADE_FROM = 40.0;
const float LUMINEL_GAME_LIGHT_GONE_AT = 48.0;
// How the game darkens a face's corner for each of the three blocks round it, in the layer of air before the face,
// that are solid (its ambient occlusion): a solid block counts 0.2 of a block of air's 1 in the mean of the four
// blocks round the corner, the face's own block of air among them.
const float LUMINEL_SOLID_SHADE = 0.2;

// A block's byte, by its world coordinates modulo the grid's edge.
float luminelGameLightByte(ivec3 block) {
    ivec3 inWindow = block & (LUMINEL_GAME_LIGHT_WINDOW - 1);
    ivec3 section = inWindow / LUMINEL_GAME_LIGHT_SECTION;
    ivec3 within = inWindow - section * LUMINEL_GAME_LIGHT_SECTION;
    int sections = LUMINEL_GAME_LIGHT_WINDOW / LUMINEL_GAME_LIGHT_SECTION;
    ivec2 texel = ivec2(section.x * LUMINEL_GAME_LIGHT_SECTION_TEXELS + within.z * 4 + within.x / 4,
        (section.z * sections + section.y) * LUMINEL_GAME_LIGHT_SECTION + within.y);
    vec4 bytes = luminelGameLightGridTexel(texel);
    int lane = within.x - within.x / 4 * 4;
    float value = lane == 0 ? bytes.r : lane == 1 ? bytes.g : lane == 2 ? bytes.b : bytes.a;
    return floor(value * 255.0 + 0.5);
}

// A block's byte as its block and sky light levels.
vec2 luminelGameLightLevels(float code) {
    float blockLevel = floor(code / 16.0);
    return vec2(blockLevel, code - blockLevel * 16.0);
}

// The game's light on one corner of a face, from the bytes of the face's own block of air (own), the two blocks beside
// the corner and the one across it in that layer of air: the mean of the four blocks' light levels, a block giving
// none taking the face's own block's, as the game blends them, through the lightmap, then darkened for those of the
// three that give no light, which in a lit place are solid, as the game darkens the corner (LUMINEL_SOLID_SHADE). x y z
// the corner's light darkened, w how much it was darkened, so that the corners' light and their darkening can be
// blended over the face apart.
vec4 luminelCornerLight(float own, float beside, float besideToo, float across) {
    vec3 others = vec3(beside, besideToo, across);
    vec3 given = step(vec3(0.5), others);
    vec3 taken = mix(vec3(own), others, given);
    vec2 mean = (luminelGameLightLevels(taken.x) + luminelGameLightLevels(taken.y) + luminelGameLightLevels(taken.z)
        + luminelGameLightLevels(own)) * 0.25;
    float shade = (1.0 + dot(mix(vec3(LUMINEL_SOLID_SHADE), vec3(1.0), given), vec3(1.0))) * 0.25;
    return vec4(luminelLightmapColour(mean) * shade, shade);
}

// The game's light on a block's face at a place, as the game's smooth lighting lights it: place is in blocks from the
// world's origin modulo the grid's edge (kept positive), half a block off the surface along worldNormal, so in the
// block of air before the face, which is taken to face along worldNormal's longest axis. Each corner of the face
// takes its light from the nine blocks of that layer of air round the place (luminelCornerLight), and the face blends
// its corners by where on it the place lies, as the game's shaders blend a face's corners. x y z the light darkened
// for the corners' solid neighbours, w how much it was darkened.
vec4 luminelGameLightOnFace(vec3 place, vec3 worldNormal) {
    vec3 extent = abs(worldNormal);
    ivec3 across = extent.x >= extent.y && extent.x >= extent.z ? ivec3(0, 1, 0) : ivec3(1, 0, 0);
    ivec3 down = extent.z >= extent.x && extent.z >= extent.y ? ivec3(0, 1, 0) : ivec3(0, 0, 1);
    ivec3 face = ivec3(floor(place));
    vec2 along = vec2(fract(dot(place, vec3(across))), fract(dot(place, vec3(down))));
    float own = luminelGameLightByte(face);
    float before = luminelGameLightByte(face - across);
    float after = luminelGameLightByte(face + across);
    float below = luminelGameLightByte(face - down);
    float above = luminelGameLightByte(face + down);
    vec4 least = luminelCornerLight(own, before, below, luminelGameLightByte(face - across - down));
    vec4 acrossCorner = luminelCornerLight(own, after, below, luminelGameLightByte(face + across - down));
    vec4 downCorner = luminelCornerLight(own, before, above, luminelGameLightByte(face - across + down));
    vec4 most = luminelCornerLight(own, after, above, luminelGameLightByte(face + across + down));
    return mix(mix(least, acrossCorner, along.x), mix(downCorner, most, along.x), along.y);
}

// How the game shades a block's face by the way it faces, from a world-space normal: 0.6 along x, 0.8 along z, and
// along y the dimension's downShade facing down and upShade facing up (0.5 and 1 in the overworld, 0.9 both in the
// Nether), and between them for a face turned between, as the game shades a slanted face. The shade along y is chosen
// in a statement of its own: Veil, which takes 1.21.1's shaders through its GLSL processor, writes a conditional out
// again without its parentheses, so one inside the sum shaded every face across as if it faced up.
float luminelFaceShade(vec3 worldNormal, float downShade, float upShade) {
    vec3 squared = worldNormal * worldNormal;
    float alongY = worldNormal.y < 0.0 ? downShade : upShade;
    return min(squared.x * 0.6 + squared.y * alongY + squared.z * 0.8, 1.0);
}

// How much the grid's light counts at a pixel, by its view-space position: 1 near the camera, fading to 0 by
// LUMINEL_GAME_LIGHT_GONE_AT, past which a surface is taken to lie in the light its light hangs in.
float luminelGameLightNear(vec3 viewPosition) {
    return 1.0 - smoothstep(LUMINEL_GAME_LIGHT_FADE_FROM, LUMINEL_GAME_LIGHT_GONE_AT, length(viewPosition));
}

// The game's own light on a pixel's surface under one of the lights lighting it, as luminelGameLightAt gives it for a
// light hanging in `hanging`, aboard a ship or not, from what it gives for no light at all (fromGrid: hanging black,
// not aboard a ship), so that a shader lighting a pixel with many lights reads the grid once for the pixel and takes
// each light's own from here. near is luminelGameLightNear of the pixel and faceShade its luminelFaceShade.
vec4 luminelGameLightUnder(vec4 fromGrid, float near, float faceShade, vec3 hanging, bool aboardShip) {
    return aboardShip ? vec4(hanging, faceShade) : vec4(fromGrid.rgb + hanging * (1.0 - near), fromGrid.a);
}

// The game's own light on a pixel's surface and how the game shaded the surface, for luminelSurface: x y z the colour
// of the light, w the shading for the face's facing (faceShades: the dimension's facing down and up) and its corners.
// viewPosition and worldNormal are the pixel's; gridPlace is luminelGridPlace of the place LUMINEL_GAME_LIGHT_LIFT off
// the surface, and cameraInGrid the camera's block modulo the grid's edge; hanging is the game's light where the
// light lighting the pixel hangs, which a surface beyond the grid is taken to lie in, and so is one lit by a light
// aboard one of Sable's ships (aboardShip), whose blocks the game lights with their plot's light, which the grid round
// the camera does not hold. A face whose own block of air is dark enough that even a level more of each light, the
// most its open neighbours can give it, stays below LUMINEL_SURFACE_DIM is taken to lie in that light, unread
// further, as luminelSurface leaves a light its own colour there anyway: a closed room at night costs a read or two.
vec4 luminelGameLightAt(vec3 viewPosition, vec3 worldNormal, vec3 gridPlace, vec3 cameraInGrid, vec3 hanging,
    bool aboardShip, vec2 faceShades) {
    float shade = luminelFaceShade(worldNormal, faceShades.x, faceShades.y);
    float near = luminelGameLightNear(viewPosition);
    if (near <= 0.0 || aboardShip) {
        return vec4(hanging, shade);
    }
    vec3 place = gridPlace + cameraInGrid + float(LUMINEL_GAME_LIGHT_WINDOW * 4);
    vec3 brightestNear = luminelLightmapColour(min(luminelGameLightLevels(luminelGameLightByte(ivec3(floor(place))))
        + 1.0, vec2(float(LUMINEL_LIGHT_LEVELS - 1))));
    if (max(max(brightestNear.r, brightestNear.g), brightestNear.b) < LUMINEL_SURFACE_DIM) {
        return vec4(mix(hanging, brightestNear, near), shade);
    }
    vec4 onFace = luminelGameLightOnFace(place, worldNormal);
    return vec4(mix(hanging, onFace.rgb / onFace.a, near), shade * mix(1.0, onFace.a, near));
}
