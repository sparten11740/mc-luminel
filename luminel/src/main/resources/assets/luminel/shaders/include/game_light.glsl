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

// Where a block's byte lies in the grid's texture, by its world coordinates modulo the grid's edge: x y its texel, z
// which of the texel's four bytes.
ivec3 luminelGameLightPlace(ivec3 block) {
    ivec3 inWindow = block & (LUMINEL_GAME_LIGHT_WINDOW - 1);
    ivec3 section = inWindow / LUMINEL_GAME_LIGHT_SECTION;
    ivec3 within = inWindow - section * LUMINEL_GAME_LIGHT_SECTION;
    int sections = LUMINEL_GAME_LIGHT_WINDOW / LUMINEL_GAME_LIGHT_SECTION;
    return ivec3(section.x * LUMINEL_GAME_LIGHT_SECTION_TEXELS + within.z * 4 + within.x / 4,
        (section.z * sections + section.y) * LUMINEL_GAME_LIGHT_SECTION + within.y, within.x - within.x / 4 * 4);
}

// One of a texel's four bytes, from 0 to 255.
float luminelGameLightLane(vec4 bytes, int lane) {
    float value = lane == 0 ? bytes.r : lane == 1 ? bytes.g : lane == 2 ? bytes.b : bytes.a;
    return floor(value * 255.0 + 0.5);
}

// A block's byte, by its world coordinates modulo the grid's edge.
float luminelGameLightByte(ivec3 block) {
    ivec3 place = luminelGameLightPlace(block);
    return luminelGameLightLane(luminelGameLightGridTexel(place.xy), place.z);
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

// For a shader that defines LUMINEL_STAND_IN and luminelGameLightWithoutTexel, a texel of a second grid laid out as
// the first: the game's light without the blocks whose own light Luminel's lights stand in for (Light.standingIn,
// render.StandIns), so that such a block's warm game light can be taken out of the picture where its light falls and
// the rest of it turned to the light's colour.
#ifdef LUMINEL_STAND_IN
// How far towards its reach a stand-in light recolours its block's game light wholly: the game's light is recoloured
// as far as this times the light's falloff (luminelFalloff), held to 1, so all of it out to three quarters of the reach
// with 8, fading back to the game's own colour at the reach.
const float LUMINEL_STAND_IN_REACHED = 8.0;
// How strong a stand-in light must be, colour times intensity and fade in its brightest channel, to recolour its
// block's game light wholly: a quarter of full strength with 4, so a light fading in or out lets the colour go
// smoothly.
const float LUMINEL_STAND_IN_STRENGTH = 4.0;
// The least a channel of the stand-in blocks' game light counts for against its brightest, when that light's own
// warm hue is taken out of it: the lightmap's block light is weak in blue, and a channel it gave nothing of cannot be
// grown from nothing.
const float LUMINEL_STAND_IN_LEAST_HUE = 0.3;

// The game's light on a pixel's surface, both grids read at once: fromGrid as luminelGameLightAt gives it for no light
// at all (hanging black, not aboard a ship), from which each light then takes its own (luminelGameLightUnder); and the
// light with the stand-in blocks (whole) and as it would be without them (rest).
struct LuminelGameLights {
    vec4 fromGrid;
    vec3 whole;
    vec3 rest;
};

// One corner of a face as both grids light it: whole as luminelCornerLight gives it from the first grid, its light
// darkened in x y z and how much it was darkened in w, and rest the second grid's light, darkened alike.
struct LuminelCornerLights {
    vec4 whole;
    vec3 rest;
};

// A block's bytes in both grids: x the first's, y the second's.
vec2 luminelGameLightBytes(ivec3 block) {
    ivec3 place = luminelGameLightPlace(block);
    return vec2(luminelGameLightLane(luminelGameLightGridTexel(place.xy), place.z),
        luminelGameLightLane(luminelGameLightWithoutTexel(place.xy), place.z));
}

// The mean light levels of four blocks round a corner, from their bytes: the face's own block's and the other three's.
vec2 luminelMeanLevels(float own, vec3 others) {
    vec3 blockLevels = floor(others / 16.0);
    float ownBlock = floor(own / 16.0);
    return vec2(dot(blockLevels, vec3(1.0)) + ownBlock, dot(others - blockLevels * 16.0, vec3(1.0))
        + own - ownBlock * 16.0) * 0.25;
}

// The game's light on one corner of a face with and without the stand-in blocks, each as luminelCornerLight gives it
// from its own grid's bytes (own, beside, besideToo, across, each x the first grid's and y the second's), darkened
// alike: which neighbours give no light, and so count as solid, is the first grid's to say, as a block of air the
// stand-in block alone lit is dark in the second.
LuminelCornerLights luminelCornerLights(vec2 own, vec2 beside, vec2 besideToo, vec2 across) {
    vec3 others = vec3(beside.x, besideToo.x, across.x);
    vec3 given = step(vec3(0.5), others);
    float shade = (1.0 + dot(mix(vec3(LUMINEL_SOLID_SHADE), vec3(1.0), given), vec3(1.0))) * 0.25;
    vec2 meanWhole = luminelMeanLevels(own.x, mix(vec3(own.x), others, given));
    vec2 meanRest = luminelMeanLevels(own.y, mix(vec3(own.y), vec3(beside.y, besideToo.y, across.y), given));
    return LuminelCornerLights(vec4(luminelLightmapColour(meanWhole) * shade, shade),
        luminelLightmapColour(meanRest) * shade);
}

// The game's light on a pixel's surface from both grids, each block of the layer of air before the face read once
// for both: fromGrid as luminelGameLightAt gives it from the first grid, and the light with the stand-in blocks and
// without them, each blended over the face from its corners as luminelGameLightOnFace blends the first grid's,
// darkened for the corners' solid neighbours alike but not for the face's facing, so that the picture times the second
// over the first is the pixel as the game would have drawn it without those blocks. viewPosition, worldNormal,
// gridPlace, cameraInGrid and faceShades as luminelGameLightAt takes them; beyond the grid the two are the same,
// nothing known to take out.
LuminelGameLights luminelStandInLight(vec3 viewPosition, vec3 worldNormal, vec3 gridPlace, vec3 cameraInGrid,
    vec2 faceShades) {
    float shade = luminelFaceShade(worldNormal, faceShades.x, faceShades.y);
    float near = luminelGameLightNear(viewPosition);
    if (near <= 0.0) {
        return LuminelGameLights(vec4(vec3(0.0), shade), vec3(1.0), vec3(1.0));
    }
    vec3 place = gridPlace + cameraInGrid + float(LUMINEL_GAME_LIGHT_WINDOW * 4);
    vec3 extent = abs(worldNormal);
    ivec3 across = extent.x >= extent.y && extent.x >= extent.z ? ivec3(0, 1, 0) : ivec3(1, 0, 0);
    ivec3 down = extent.z >= extent.x && extent.z >= extent.y ? ivec3(0, 1, 0) : ivec3(0, 0, 1);
    ivec3 face = ivec3(floor(place));
    vec2 along = vec2(fract(dot(place, vec3(across))), fract(dot(place, vec3(down))));
    vec2 own = luminelGameLightBytes(face);
    vec2 before = luminelGameLightBytes(face - across);
    vec2 after = luminelGameLightBytes(face + across);
    vec2 below = luminelGameLightBytes(face - down);
    vec2 above = luminelGameLightBytes(face + down);
    LuminelCornerLights least = luminelCornerLights(own, before, below, luminelGameLightBytes(face - across - down));
    LuminelCornerLights acrossCorner = luminelCornerLights(own, after, below,
        luminelGameLightBytes(face + across - down));
    LuminelCornerLights downCorner = luminelCornerLights(own, before, above,
        luminelGameLightBytes(face - across + down));
    LuminelCornerLights most = luminelCornerLights(own, after, above, luminelGameLightBytes(face + across + down));
    vec4 whole = mix(mix(least.whole, acrossCorner.whole, along.x), mix(downCorner.whole, most.whole, along.x),
        along.y);
    vec3 rest = mix(mix(least.rest, acrossCorner.rest, along.x), mix(downCorner.rest, most.rest, along.x), along.y);
    vec3 brightestNear = luminelLightmapColour(min(luminelGameLightLevels(own.x) + 1.0,
        vec2(float(LUMINEL_LIGHT_LEVELS - 1))));
    vec4 fromGrid = max(max(brightestNear.r, brightestNear.g), brightestNear.b) < LUMINEL_SURFACE_DIM
        ? vec4(mix(vec3(0.0), brightestNear, near), shade)
        : vec4(mix(vec3(0.0), whole.rgb / whole.a, near), shade * mix(1.0, whole.a, near));
    return LuminelGameLights(fromGrid, whole.rgb, mix(whole.rgb, min(rest, whole.rgb), near));
}

// The brightest channel of a colour.
float luminelBrightest(vec3 colour) {
    return max(max(colour.r, colour.g), colour.b);
}

// The hue of the game's own block light as a lamp shows it on white a block off in the dark, a warm white.
const vec3 LUMINEL_BLOCK_LIGHT_HUE = vec3(1.0, 0.9, 0.7);
// How far from that hue a stand-in light's must lie, in its farthest channel, to be wholly a colour of its own.
const float LUMINEL_STAND_IN_OWN_HUE = 0.3;
// How bright the stand-in blocks' share of the game's light must be at a pixel, in its brightest channel, for its hue
// to be told from the 8-bit lightmap.
const float LUMINEL_STAND_IN_HUE_KNOWN = 8.0 / 255.0;

// How far a hue, of full strength in its brightest channel, is the game's own block light's: 1 at
// LUMINEL_BLOCK_LIGHT_HUE and close by, falling smoothly to 0 for a hue LUMINEL_STAND_IN_OWN_HUE from it.
float luminelLikeGameLight(vec3 hue) {
    return 1.0 - smoothstep(0.0, LUMINEL_STAND_IN_OWN_HUE, luminelBrightest(abs(hue - LUMINEL_BLOCK_LIGHT_HUE)));
}

// The hue of what the stand-in blocks add to the game's light at a pixel, from what luminelStandInLight gave, in
// x y z, and how far it is known in w: warmer under a moonlit sky than in the dark, as the lightmap is no sum of block
// and sky light.
vec4 luminelStandInGameHue(LuminelGameLights gameLight) {
    vec3 share = max(gameLight.whole - gameLight.rest, vec3(0.0));
    float brightest = luminelBrightest(share);
    return vec4(max(share / max(brightest, LUMINEL_SURFACE_LEAST_LIGHT), vec3(LUMINEL_STAND_IN_LEAST_HUE)),
        smoothstep(LUMINEL_SURFACE_LEAST_LIGHT, LUMINEL_STAND_IN_HUE_KNOWN, brightest));
}

// A stand-in light's hue as it shows at a pixel: its own, turned to the hue its blocks' game light had there (gameHue,
// luminelStandInGameHue) as far as it is that light's colour (like), so that a warm-white light reads as warm as the
// game's light it stands in for.
vec3 luminelStandInHue(vec3 hue, float like, vec4 gameHue) {
    return mix(hue, gameHue.rgb, like * gameHue.a);
}

// A stand-in light's colour as it shows at a pixel, from its colour vec4 as packed: its strength in the hue
// luminelStandInHue gives, as far as it stands in.
vec3 luminelStandInColour(vec4 colour, vec4 gameHue) {
    float strength = luminelBrightest(colour.rgb);
    vec3 hue = colour.rgb / max(strength, 1e-4);
    return strength * luminelStandInHue(hue, luminelLikeGameLight(hue) * luminelStandInShare(colour), gameHue);
}

// How strong the stand-in lights' own light at a pixel must be in its brightest channel to replace the stand-in
// blocks' share of the game's light there wholly (luminelStandInBase), from what luminelStandInLight gave and the
// game's shade for the face's facing: so strong, more of it changes nothing; 0 where there is no share to replace.
float luminelStandInEnough(LuminelGameLights gameLight, float faceShade) {
    float brightest = luminelBrightest(max(gameLight.whole - gameLight.rest, vec3(0.0)));
    return brightest <= LUMINEL_SURFACE_LEAST_LIGHT ? 0.0 : brightest * faceShade;
}

// The scene at a pixel with the stand-in blocks' game light changed for the lights standing in for them: scene is what
// the pixel shows, gameLight what luminelStandInLight gave and faceShade the game's shade for the face's facing. The
// blocks' share of the picture, the scene times their share of the game's light, is first cut by what the stand-in
// lights themselves deliver there (direct, the sum of their light before the surface's colour, shadows counted)
// against that share of the game's light, so that a light as strong as its block's game light replaces it wholly and
// a weaker one takes out only what it gives back, the pixel never left darker in its brightest channel. What is left
// of the share is recoloured from the game's warm white to the lights' colour (tint, of full strength in its
// brightest channel) as far as recoloured says, from 0 to 1, keeping its brightness, so that the block's game light
// round corners and on faces turned from the light, where the light itself gives nothing, is that light's colour too.
vec3 luminelStandInBase(vec3 scene, LuminelGameLights gameLight, float faceShade, vec3 direct, vec3 tint,
    float recoloured) {
    vec3 share = max(gameLight.whole - gameLight.rest, vec3(0.0));
    float brightest = luminelBrightest(share);
    if (brightest <= LUMINEL_SURFACE_LEAST_LIGHT) {
        return scene;
    }
    vec3 blocksPart = scene * clamp(share / max(gameLight.whole, vec3(LUMINEL_SURFACE_LEAST_LIGHT)), 0.0, 1.0);
    float replaced = clamp(luminelBrightest(direct) / (brightest * faceShade), 0.0, 1.0);
    vec3 warm = max(share / brightest, vec3(LUMINEL_STAND_IN_LEAST_HUE));
    vec3 recolour = mix(vec3(1.0), tint / warm, recoloured);
    return clamp(scene - blocksPart + blocksPart * (1.0 - replaced) * recolour, 0.0, 1.0);
}
#endif
