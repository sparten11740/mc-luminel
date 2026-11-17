// The game's own light on a lit pixel's surface, for taking it out of the surface's colour (luminelSurface): block and
// sky light round the camera (render.GameLightGrid), read in the layer of air before the face and blended over it as
// the game's smooth lighting does, through the lightmap. Imported once luminelGameLightGridTexel and
// luminelLightmapColour (levels 0 to 15 and between) are defined: not declared here, as Veil fails on a function
// declared without its body.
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
// How far off a lit surface, along its normal, the grid is read, in blocks: the middle of the block of air the game
// lights the face by.
const float LUMINEL_GAME_LIGHT_LIFT = 0.5;
// From how far from the camera, in blocks, the grid's light gives way to the light where a surface's light hangs, and
// where it is gone: the grid holds every block within 48.
const float LUMINEL_GAME_LIGHT_FADE_FROM = 40.0;
const float LUMINEL_GAME_LIGHT_GONE_AT = 48.0;
// What a solid block of the three round a face's corner counts for, against air's 1, in the mean of the corner's four
// blocks: the game's ambient occlusion.
const float LUMINEL_SOLID_SHADE = 0.2;

// Where a block's byte lies in the grid's texture: x y its texel, z which of its four bytes.
ivec3 luminelGameLightPlace(ivec3 block) {
    ivec3 inWindow = block & (LUMINEL_GAME_LIGHT_WINDOW - 1);
    ivec3 section = inWindow / LUMINEL_GAME_LIGHT_SECTION;
    ivec3 within = inWindow - section * LUMINEL_GAME_LIGHT_SECTION;
    int sections = LUMINEL_GAME_LIGHT_WINDOW / LUMINEL_GAME_LIGHT_SECTION;
    return ivec3(section.x * LUMINEL_GAME_LIGHT_SECTION_TEXELS + within.z * 4 + within.x / 4,
        (section.z * sections + section.y) * LUMINEL_GAME_LIGHT_SECTION + within.y, within.x - within.x / 4 * 4);
}

// The least light level round a corner at which a block there holding no light is known to be solid, as air beside it
// would hold at most two levels less; round a darker corner it is taken for air.
const float LUMINEL_SOLID_KNOWN = 3.0;

// One of a texel's four bytes, 0 to 255.
float luminelGameLightLane(vec4 bytes, int lane) {
    float value = lane == 0 ? bytes.r : lane == 1 ? bytes.g : lane == 2 ? bytes.b : bytes.a;
    return floor(value * 255.0 + 0.5);
}

float luminelGameLightByte(ivec3 block) {
    ivec3 place = luminelGameLightPlace(block);
    return luminelGameLightLane(luminelGameLightGridTexel(place.xy), place.z);
}

// A block's byte as its block and sky light levels.
vec2 luminelGameLightLevels(float code) {
    float blockLevel = floor(code / 16.0);
    return vec2(blockLevel, code - blockLevel * 16.0);
}

// The brighter of a block's two light levels, from its byte.
float luminelBrighterLevel(float code) {
    vec2 levels = luminelGameLightLevels(code);
    return max(levels.x, levels.y);
}

// How much the game darkened a corner for the solid ones of the three blocks round it (given: 1 for each holding
// light): a block without light counts as solid only round a corner bright enough to tell (LUMINEL_SOLID_KNOWN),
// which every face sharing the corner sees alike.
float luminelCornerShade(float own, vec3 others, vec3 given) {
    float brightest = max(max(luminelBrighterLevel(own), luminelBrighterLevel(others.x)),
        max(luminelBrighterLevel(others.y), luminelBrighterLevel(others.z)));
    vec3 solid = (1.0 - given) * step(LUMINEL_SOLID_KNOWN, brightest);
    return (1.0 + dot(mix(vec3(1.0), vec3(LUMINEL_SOLID_SHADE), solid), vec3(1.0))) * 0.25;
}

// The game's light on one corner of a face, from the bytes of the face's own block of air, the two beside the corner
// and the one across it: the mean of their levels, a block giving none taking own's, through the lightmap, darkened
// for the solid ones. xyz the light darkened, w the darkening, so the corners' light and darkening blend apart.
vec4 luminelCornerLight(float own, float beside, float besideToo, float across) {
    vec3 others = vec3(beside, besideToo, across);
    vec3 given = step(vec3(0.5), others);
    vec3 taken = mix(vec3(own), others, given);
    vec2 mean = (luminelGameLightLevels(taken.x) + luminelGameLightLevels(taken.y) + luminelGameLightLevels(taken.z)
        + luminelGameLightLevels(own)) * 0.25;
    float shade = luminelCornerShade(own, others, given);
    return vec4(luminelLightmapColour(mean) * shade, shade);
}

// The face a place lies before: face the block of air holding it, across and down the steps over the face, taken to
// face along worldNormal's longest axis, along where on it the place lies.
void luminelFaceAt(vec3 place, vec3 worldNormal, out ivec3 face, out ivec3 across, out ivec3 down, out vec2 along) {
    vec3 extent = abs(worldNormal);
    across = extent.x >= extent.y && extent.x >= extent.z ? ivec3(0, 1, 0) : ivec3(1, 0, 0);
    down = extent.z >= extent.x && extent.z >= extent.y ? ivec3(0, 1, 0) : ivec3(0, 0, 1);
    face = ivec3(floor(place));
    along = vec2(fract(dot(place, vec3(across))), fract(dot(place, vec3(down))));
}

// The game's light on a face at a place, as smooth lighting gives it: place in blocks modulo the grid's edge, kept
// positive, half a block off the surface. Each corner takes its light from the layer of air round the place and the
// face blends them by where the place lies; xyz the light darkened for solid neighbours, w the darkening.
vec4 luminelGameLightOnFace(vec3 place, vec3 worldNormal) {
    ivec3 face;
    ivec3 across;
    ivec3 down;
    vec2 along;
    luminelFaceAt(place, worldNormal, face, across, down, along);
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

// How the game shades a face by its world normal: 0.6 along x, 0.8 along z, the dimension's downShade or upShade along
// y, and between them for a slanted face. alongY is a statement of its own: Veil writes a conditional out without its
// parentheses, which inside the sum shaded every face as if it faced up.
float luminelFaceShade(vec3 worldNormal, float downShade, float upShade) {
    vec3 squared = worldNormal * worldNormal;
    float alongY = worldNormal.y < 0.0 ? downShade : upShade;
    return min(squared.x * 0.6 + squared.y * alongY + squared.z * 0.8, 1.0);
}

// How much the grid's light counts at a view-space position: 1 near the camera, 0 by LUMINEL_GAME_LIGHT_GONE_AT.
float luminelGameLightNear(vec3 viewPosition) {
    return 1.0 - smoothstep(LUMINEL_GAME_LIGHT_FADE_FROM, LUMINEL_GAME_LIGHT_GONE_AT, length(viewPosition));
}

// luminelGameLightAt for a light hanging in `hanging`, aboard a ship or not, from fromGrid, what it gives for no light,
// so the grid is read once a pixel however many lights it has.
vec4 luminelGameLightUnder(vec4 fromGrid, float near, float faceShade, vec3 hanging, bool aboardShip) {
    return aboardShip ? vec4(hanging, faceShade) : vec4(fromGrid.rgb + hanging * (1.0 - near), fromGrid.a);
}

// The game's light on a pixel's surface and its shading, for luminelSurface: xyz the light, w the shading for the
// face's facing (faceShades: the dimension's down and up) and corners. gridPlace is luminelGridPlace of the place
// LUMINEL_GAME_LIGHT_LIFT off the surface, cameraInGrid the camera's block modulo the grid's edge; hanging, the light
// where the pixel's light hangs, serves beyond the grid and for a light aboard a ship, whose plot the grid lacks.
vec4 luminelGameLightAt(vec3 viewPosition, vec3 worldNormal, vec3 gridPlace, vec3 cameraInGrid, vec3 hanging,
    bool aboardShip, vec2 faceShades) {
    float shade = luminelFaceShade(worldNormal, faceShades.x, faceShades.y);
    float near = luminelGameLightNear(viewPosition);
    if (near <= 0.0 || aboardShip) {
        return vec4(hanging, shade);
    }
    vec3 place = gridPlace + cameraInGrid + float(LUMINEL_GAME_LIGHT_WINDOW * 4);
    vec4 onFace = luminelGameLightOnFace(place, worldNormal);
    return vec4(mix(hanging, onFace.rgb / onFace.a, near), shade * mix(1.0, onFace.a, near));
}

// How far a pixel steps back into its surface to find the block it belongs to, in blocks: against its normal, less
// than a carpet is thick, and on along the view ray for a pixel at a block's edge whose normal is the next face's.
const float LUMINEL_SURFACE_BLOCK_STEP = 1.0 / 32.0;
const float LUMINEL_SURFACE_BLOCK_ON = 1.0 / 64.0;

// The contrast a palette texel's full alpha stands for, and the alpha that many steps above no contrast's
// (render.SurfacePalette).
const float LUMINEL_SURFACE_MOST_CONTRAST = 0.5;
const float LUMINEL_SURFACE_CONTRAST_STEPS = 240.0;

// How bright a pixel shows in the picture, in its brightest channel, from where its block's colour starts to give way
// to the picture's reading alone and where it is no longer read: so bright, the picture's steps show no contour.
const float LUMINEL_SURFACE_BRIGHT_FROM = 0.4;
const float LUMINEL_SURFACE_BRIGHT = 0.6;

// The own colour of the block a pixel's surface belongs to, on the face the pixel shows, from the surface grid (a
// byte a block laid out as the game light's, naming a column of the palette, whose rows are the faces down, up,
// north, south, west and east, a texel's alpha the face's contrast): counting for nothing for a block without one,
// for anything in no such block, beyond the grid, and where scene, what the pixel shows, is bright. With
// luminelSurfaceGridTexel and luminelSurfacePaletteTexel defined; cameraFraction and cameraInGrid as
// luminelGameLightAt's.
LuminelBlock luminelBlockColour(vec3 position, vec3 normal, vec3 scene, mat4 viewToWorld, vec3 cameraFraction,
    vec3 cameraInGrid) {
    float counts = luminelGameLightNear(position) * (1.0 - smoothstep(LUMINEL_SURFACE_BRIGHT_FROM,
        LUMINEL_SURFACE_BRIGHT, max(max(scene.r, scene.g), scene.b)));
    if (counts <= 0.0) {
        return LuminelBlock(vec3(0.0), 0.0, 0.0);
    }
    vec3 inside = position + normalize(position) * LUMINEL_SURFACE_BLOCK_ON - normal * LUMINEL_SURFACE_BLOCK_STEP;
    vec3 place = luminelGridPlace(inside, viewToWorld, cameraFraction) + cameraInGrid
        + float(LUMINEL_GAME_LIGHT_WINDOW * 4);
    ivec3 texel = luminelGameLightPlace(ivec3(floor(place)));
    int entry = int(luminelGameLightLane(luminelSurfaceGridTexel(texel.xy), texel.z));
    if (entry == 0) {
        return LuminelBlock(vec3(0.0), 0.0, 0.0);
    }
    vec3 worldNormal = mat3(viewToWorld) * normal;
    vec3 extent = abs(worldNormal);
    int face = worldNormal.y < 0.0 ? 0 : 1;
    if (extent.z >= extent.x && extent.z >= extent.y) {
        face = worldNormal.z < 0.0 ? 2 : 3;
    } else if (extent.x >= extent.y) {
        face = worldNormal.x < 0.0 ? 4 : 5;
    }
    vec4 colour = luminelSurfacePaletteTexel(ivec2(entry, face));
    float contrast = (colour.a * 255.0 - 1.0) / LUMINEL_SURFACE_CONTRAST_STEPS * LUMINEL_SURFACE_MOST_CONTRAST;
    return LuminelBlock(colour.rgb, max(contrast, 0.0), colour.a > 0.0 ? counts : 0.0);
}

// With LUMINEL_STAND_IN and luminelGameLightWithoutTexel defined: a second grid laid out as the first, the game's light
// without the blocks lights stand in for (render.StandIns), so their warm light can be taken out of the picture and
// the rest turned to the lights' colour.
#ifdef LUMINEL_STAND_IN
// How far a stand-in light recolours its block's game light: this times its falloff, held to 1, so wholly out to three
// quarters of its reach with 8, fading to the game's own colour at the reach.
const float LUMINEL_STAND_IN_REACHED = 8.0;
// How strong a stand-in light must be, in its brightest channel, to recolour wholly: a 64th with 64, so a dim light
// turns all of its blocks' game light to its hue, and only one going black, which has no hue, lets it go.
const float LUMINEL_STAND_IN_STRENGTH = 64.0;
// The least a channel of the stand-in blocks' game light counts against its brightest when its warm hue is taken out:
// the lightmap's block light is weak in blue, and a channel cannot be grown from nothing.
const float LUMINEL_STAND_IN_LEAST_HUE = 0.3;

// The game's light on a pixel's surface from both grids: fromGrid as luminelGameLightAt gives it for no light, and the
// light with the stand-in blocks (whole) and without them (rest).
struct LuminelGameLights {
    vec4 fromGrid;
    vec3 whole;
    vec3 rest;
};

// One corner as both grids light it: whole as luminelCornerLight gives it, rest the second grid's light darkened alike.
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

// The mean light levels of a corner's four blocks, from their bytes.
vec2 luminelMeanLevels(float own, vec3 others) {
    vec3 blockLevels = floor(others / 16.0);
    float ownBlock = floor(own / 16.0);
    return vec2(dot(blockLevels, vec3(1.0)) + ownBlock, dot(others - blockLevels * 16.0, vec3(1.0))
        + own - ownBlock * 16.0) * 0.25;
}

// A corner with and without the stand-in blocks (each byte x the first grid's, y the second's), darkened alike: the
// first grid says which neighbours count as solid, as air only a stand-in block lit is dark in the second.
LuminelCornerLights luminelCornerLights(vec2 own, vec2 beside, vec2 besideToo, vec2 across) {
    vec3 others = vec3(beside.x, besideToo.x, across.x);
    vec3 given = step(vec3(0.5), others);
    float shade = luminelCornerShade(own.x, others, given);
    vec2 meanWhole = luminelMeanLevels(own.x, mix(vec3(own.x), others, given));
    vec2 meanRest = luminelMeanLevels(own.y, mix(vec3(own.y), vec3(beside.y, besideToo.y, across.y), given));
    return LuminelCornerLights(vec4(luminelLightmapColour(meanWhole) * shade, shade),
        luminelLightmapColour(meanRest) * shade);
}

// The game's light on a pixel's surface from both grids, each block read once: fromGrid as luminelGameLightAt gives it,
// and the light with and without the stand-in blocks, darkened for solid neighbours but not the face's facing, so the
// scene times the second over the first is the pixel as the game would draw it without them. Arguments as
// luminelGameLightAt's; beyond the grid both are the same.
LuminelGameLights luminelStandInLight(vec3 viewPosition, vec3 worldNormal, vec3 gridPlace, vec3 cameraInGrid,
    vec2 faceShades) {
    float shade = luminelFaceShade(worldNormal, faceShades.x, faceShades.y);
    float near = luminelGameLightNear(viewPosition);
    if (near <= 0.0) {
        return LuminelGameLights(vec4(vec3(0.0), shade), vec3(1.0), vec3(1.0));
    }
    vec3 place = gridPlace + cameraInGrid + float(LUMINEL_GAME_LIGHT_WINDOW * 4);
    ivec3 face;
    ivec3 across;
    ivec3 down;
    vec2 along;
    luminelFaceAt(place, worldNormal, face, across, down, along);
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
    vec4 fromGrid = vec4(mix(vec3(0.0), whole.rgb / whole.a, near), shade * mix(1.0, whole.a, near));
    return LuminelGameLights(fromGrid, whole.rgb, mix(whole.rgb, min(rest, whole.rgb), near));
}

float luminelBrightest(vec3 colour) {
    return max(max(colour.r, colour.g), colour.b);
}

// The hue of the game's own block light as a lamp shows it on white a block off in the dark, a warm white.
const vec3 LUMINEL_BLOCK_LIGHT_HUE = vec3(1.0, 0.9, 0.7);
// How far from that hue a stand-in light's must lie, in its farthest channel, to be wholly a colour of its own.
const float LUMINEL_STAND_IN_OWN_HUE = 0.3;
// The least brightest channel of the stand-in blocks' share at which its hue is known.
const float LUMINEL_STAND_IN_HUE_KNOWN = 8.0 / 255.0;

// How far a hue, full in its brightest channel, is the game's block light's: 1 there, 0 from LUMINEL_STAND_IN_OWN_HUE.
float luminelLikeGameLight(vec3 hue) {
    return 1.0 - smoothstep(0.0, LUMINEL_STAND_IN_OWN_HUE, luminelBrightest(abs(hue - LUMINEL_BLOCK_LIGHT_HUE)));
}

// The hue the stand-in blocks add to the game's light at a pixel (xyz), and how far it is known (w).
vec4 luminelStandInGameHue(LuminelGameLights gameLight) {
    vec3 share = max(gameLight.whole - gameLight.rest, vec3(0.0));
    float brightest = luminelBrightest(share);
    return vec4(max(share / max(brightest, LUMINEL_SURFACE_LEAST_LIGHT), vec3(LUMINEL_STAND_IN_LEAST_HUE)),
        smoothstep(LUMINEL_SURFACE_LEAST_LIGHT, LUMINEL_STAND_IN_HUE_KNOWN, brightest));
}

// A stand-in light's hue at a pixel: its own, turned to its blocks' game-light hue as far as it is that light's colour.
vec3 luminelStandInHue(vec3 hue, float like, vec4 gameHue) {
    return mix(hue, gameHue.rgb, like * gameHue.a);
}

// A stand-in light's colour at a pixel: its strength in the hue luminelStandInHue gives, as far as it stands in.
vec3 luminelStandInColour(vec4 colour, vec4 gameHue) {
    float strength = luminelBrightest(colour.rgb);
    vec3 hue = colour.rgb / max(strength, 1e-4);
    return strength * luminelStandInHue(hue, luminelLikeGameLight(hue) * luminelStandInShare(colour), gameHue);
}

// How strong the stand-in lights' own light at a pixel must be, in its brightest channel, to replace their blocks'
// share of the game's light wholly (luminelStandInBase), so more changes nothing; 0 with no share to replace.
float luminelStandInEnough(LuminelGameLights gameLight, float faceShade) {
    float brightest = luminelBrightest(max(gameLight.whole - gameLight.rest, vec3(0.0)));
    return brightest <= LUMINEL_SURFACE_LEAST_LIGHT ? 0.0 : brightest * faceShade;
}

// The scene at a pixel with the stand-in blocks' game light changed for their lights'. The blocks' share of the picture
// is cut by what the lights themselves deliver (direct, before the surface's colour, shadows counted) against that
// share, so a light as strong as its block's game light replaces it and a weaker one takes out only what it gives
// back, never darkening the brightest channel. The rest of the share turns from warm white to tint (full in its
// brightest channel) as far as recoloured says, so the block's light round corners is the light's colour too.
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

// How far a pixel steps back into its surface to find its block, in blocks: against its normal, and on along the view
// ray for a pixel at a block's edge whose normal is the next face's.
const float LUMINEL_FACE_BLOCK_STEP = 1.0 / 16.0;
const float LUMINEL_FACE_BLOCK_ON = 1.0 / 64.0;
// How far inside a block a light must lie to be in it, in blocks: a strip lying on a wall is in neither block
// (StandInPlaces.TOUCH).
const float LUMINEL_IN_BLOCK = 1.0 / 64.0;

// Where a pixel lies from the least corner of its surface's block, in world axes.
vec3 luminelFromFaceBlock(vec3 position, vec3 normal, mat4 viewToWorld, vec3 cameraFraction) {
    vec3 place = luminelGridPlace(position, viewToWorld, cameraFraction);
    vec3 stepped = mat3(viewToWorld)
        * (normalize(position) * LUMINEL_FACE_BLOCK_ON - normal * LUMINEL_FACE_BLOCK_STEP);
    return place - floor(place + stepped);
}

// Whether a light lies in a pixel's surface block: fromBlock is luminelFromFaceBlock of the pixel, toLight the
// view-space way to the light's nearest point.
bool luminelInFaceBlock(vec3 fromBlock, vec3 toLight, mat3 toWorld) {
    vec3 inBlock = fromBlock + toWorld * toLight;
    return all(greaterThan(inBlock, vec3(LUMINEL_IN_BLOCK))) && all(lessThan(inBlock, vec3(1.0 - LUMINEL_IN_BLOCK)));
}
#endif
