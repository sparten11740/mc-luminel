// The game's own light on a lit pixel's surface, for taking it out of the surface's color (luminelSurface): block and
// sky light round the camera (render.GameLightGrid), read in the layer of air before the face and blended over it as
// the game's smooth lighting does, through the lightmap, and through the lightmap without its flicker too
// (render.SteadyLightmap), what the shader judges by. Imported after lighting.glsl and game_light_grid.glsl, once
// luminelLightmapColor and luminelSteadyLightmapColor (levels 0 to 15 and between) are defined: not declared here,
// as Veil fails on a function declared without its body.

// How far off a lit surface, along its normal, the grid is read, in blocks: the middle of the block of air the game
// lights the face by.
const float LUMINEL_GAME_LIGHT_LIFT = 0.5;
// What a solid block of the three round a face's corner counts for, against air's 1, in the mean of the corner's four
// blocks: the game's ambient occlusion.
const float LUMINEL_SOLID_SHADE = 0.2;

// The least light level round a corner at which a block there holding no light is known to be solid, as air beside it
// would hold at most two levels less; round a darker corner it is taken for air.
const float LUMINEL_SOLID_KNOWN = 3.0;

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
// for the solid ones. xyz the light darkened, w the darkening, so the corners' light and darkening blend apart; steady
// the light darkened through the lightmap without its flicker.
vec4 luminelCornerLight(float own, float beside, float besideToo, float across, out vec3 steady) {
    vec3 others = vec3(beside, besideToo, across);
    vec3 given = step(vec3(0.5), others);
    vec3 taken = mix(vec3(own), others, given);
    vec2 mean = (luminelGameLightLevels(taken.x) + luminelGameLightLevels(taken.y) + luminelGameLightLevels(taken.z)
        + luminelGameLightLevels(own)) * 0.25;
    float shade = luminelCornerShade(own, others, given);
    steady = luminelSteadyLightmapColor(mean) * shade;
    return vec4(luminelLightmapColor(mean) * shade, shade);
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
// face blends them by where the place lies; xyz the light darkened for solid neighbors, w the darkening, steady that
// light without the lightmap's flicker. everyTexel as luminelGameLightRow's.
vec4 luminelGameLightOnFace(vec3 place, vec3 worldNormal, bool everyTexel, out vec3 steady) {
    ivec3 face;
    ivec3 across;
    ivec3 down;
    vec2 along;
    luminelFaceAt(place, worldNormal, face, across, down, along);
    vec3 belowRow = luminelGameLightRow(face - down, across, false, everyTexel);
    vec3 row = luminelGameLightRow(face, across, false, everyTexel);
    vec3 aboveRow = luminelGameLightRow(face + down, across, false, everyTexel);
    vec3 leastSteady;
    vec3 acrossSteady;
    vec3 downSteady;
    vec3 mostSteady;
    vec4 least = luminelCornerLight(row.y, row.x, belowRow.y, belowRow.x, leastSteady);
    vec4 acrossCorner = luminelCornerLight(row.y, row.z, belowRow.y, belowRow.z, acrossSteady);
    vec4 downCorner = luminelCornerLight(row.y, row.x, aboveRow.y, aboveRow.x, downSteady);
    vec4 most = luminelCornerLight(row.y, row.z, aboveRow.y, aboveRow.z, mostSteady);
    steady = mix(mix(leastSteady, acrossSteady, along.x), mix(downSteady, mostSteady, along.x), along.y);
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

// luminelGameLightAt for a light hanging in `hanging`, aboard a ship or not, from fromGrid, what it gives for no light,
// so the grid is read once a pixel however many lights it has.
vec4 luminelGameLightUnder(vec4 fromGrid, float near, float faceShade, vec3 hanging, bool aboardShip) {
    return aboardShip ? vec4(hanging, faceShade) : vec4(fromGrid.rgb + hanging * (1.0 - near), fromGrid.a);
}

// The game's light on a pixel's surface and its shading, for luminelSurface: xyz the light, w the shading for the
// face's facing (faceShades: the dimension's down and up) and corners, steady the light without the lightmap's flicker.
// gridPlace is luminelGridPlace of the place LUMINEL_GAME_LIGHT_LIFT off the surface, cameraInGrid the camera's block
// modulo the grid's edge; hanging, the light where the pixel's light hangs, and hangingSteady likewise, serve beyond
// the grid and for a light aboard a ship, whose plot the grid lacks; everyTexel as luminelGameLightRow's.
vec4 luminelGameLightAt(vec3 viewPosition, vec3 worldNormal, vec3 gridPlace, vec3 cameraInGrid, vec3 hanging,
    vec3 hangingSteady, bool aboardShip, vec2 faceShades, bool everyTexel, out vec3 steady) {
    float shade = luminelFaceShade(worldNormal, faceShades.x, faceShades.y);
    float near = luminelGameLightNear(viewPosition);
    steady = hangingSteady;
    if (near <= 0.0 || aboardShip) {
        return vec4(hanging, shade);
    }
    vec3 place = luminelInGrid(gridPlace, cameraInGrid);
    vec3 steadyOnFace;
    vec4 onFace = luminelGameLightOnFace(place, worldNormal, everyTexel, steadyOnFace);
    steady = mix(hangingSteady, steadyOnFace / onFace.a, near);
    return vec4(mix(hanging, onFace.rgb / onFace.a, near), shade * mix(1.0, onFace.a, near));
}

// How far a pixel steps back against its normal to find the block its color is of, in blocks: less than a carpet is
// thick.
const float LUMINEL_SURFACE_BLOCK_STEP = 1.0 / 32.0;
// How far a pixel at a block's edge whose normal is the next face's steps on along the view ray to come into its block:
// so many steps of a 24-bit depth there, six times the most a pixel lies off its plane at the steepest slopes
// measured, and at most a 64th of a block. The depth from 26.2 on is finer, and the step then longer than it needs.
const float LUMINEL_FACE_BLOCK_ON_STEPS = 32.0;
const float LUMINEL_FACE_BLOCK_ON_MOST = 1.0 / 64.0;
// How far one step of a 24-bit depth moves a surface along the view ray, per block of distance squared: 2^-24 over
// the game's near plane.
const float LUMINEL_DEPTH_STEP_ALONG = 2.0 * LUMINEL_DEPTH_TILT;

// That step along the view ray from a view-space position.
vec3 luminelStepOn(vec3 position) {
    float far = length(position);
    float on = min(LUMINEL_FACE_BLOCK_ON_STEPS * LUMINEL_DEPTH_STEP_ALONG * far * far, LUMINEL_FACE_BLOCK_ON_MOST);
    return position * (on / far);
}

// The contrast a palette texel's full alpha stands for, and the alpha that many steps above no contrast's
// (render.SurfacePalette).
const float LUMINEL_SURFACE_MOST_CONTRAST = 0.5;
const float LUMINEL_SURFACE_CONTRAST_STEPS = 240.0;

// How bright a pixel shows in the picture, in its brightest channel, from where its block's color starts to give way
// to the picture's reading alone and where wholly: so bright, the picture's steps show no contour.
const float LUMINEL_SURFACE_BRIGHT_FROM = 0.4;
const float LUMINEL_SURFACE_BRIGHT = 0.6;

// How far along the view ray a pixel steps into its surface to find whether it is a block's, in blocks: well past the
// depth's error along the ray, three thousandths of a block at 48 blocks on a 24-bit depth.
const float LUMINEL_SURFACE_RAY_STEP = 1.0 / 16.0;

// Whether a pixel's surface may be a block's face: in a block with colors of the surface grid, or beyond the grid,
// where nothing is known but the depth's noise. An entity in the air, as a ship's blocks drawn where the world holds
// none, is not. Found along the view ray alone, so the read waits for no normal; arguments as luminelBlockColor's.
bool luminelMayBeBlockFace(vec3 position, mat4 viewToWorld, vec3 cameraFraction, vec3 cameraInGrid) {
    if (luminelGameLightNear(position) <= 0.0) {
        return true;
    }
    vec3 inside = position + normalize(position) * LUMINEL_SURFACE_RAY_STEP;
    vec3 place = luminelInGrid(luminelGridPlace(inside, viewToWorld, cameraFraction), cameraInGrid);
    ivec3 texel = luminelGameLightPlace(ivec3(floor(place)));
    return luminelGameLightLane(luminelSurfaceGridTexel(texel.xy), texel.z) > 0.5;
}

// The surface grid's entry for the block a place from the camera's block lies in, 0 for none. The block is counted from
// the camera's before the grid's offset is added, past which floats lie too far apart to tell a seam's sides near it.
int luminelSurfaceEntry(vec3 place, vec3 cameraInGrid) {
    ivec3 texel = luminelGameLightPlace(ivec3(floor(place)) + ivec3(cameraInGrid));
    return int(luminelGameLightLane(luminelSurfaceGridTexel(texel.xy), texel.z));
}

// How far a block's own color, known as far as `known` says, counts on a pixel of it showing scene: less where the
// picture is bright.
float luminelBlockCounts(float known, vec3 scene) {
    return known * (1.0 - smoothstep(LUMINEL_SURFACE_BRIGHT_FROM, LUMINEL_SURFACE_BRIGHT,
        max(max(scene.r, scene.g), scene.b)));
}

// The own color of the block a pixel's surface belongs to, on the face the pixel shows, from the surface grid (a
// byte a block laid out as the game light's, naming a column of the palette, whose rows are the faces down, up,
// north, south, west and east, a texel's alpha the face's contrast): unknown, all 0, for a block without one, anything
// in no such block and beyond the grid; counting for nothing where scene, what the pixel shows, is bright. With
// luminelSurfaceGridTexel and luminelSurfacePaletteTexel defined; cameraFraction and cameraInGrid as
// luminelGameLightAt's.
LuminelBlock luminelBlockColor(vec3 position, vec3 normal, vec3 scene, mat4 viewToWorld, vec3 cameraFraction,
    vec3 cameraInGrid) {
    float known = luminelGameLightNear(position);
    if (known <= 0.0) {
        return LuminelBlock(vec3(0.0), 0.0, 0.0, 0.0);
    }
    // Straight behind the face: a step along the view ray would take a floor by a wall's foot for the block under the
    // wall. Only where nothing lies there, as at a block's edge with the next face's normal, on along the ray.
    vec3 behind = luminelGridPlace(position - normal * LUMINEL_SURFACE_BLOCK_STEP, viewToWorld, cameraFraction);
    int entry = luminelSurfaceEntry(behind, cameraInGrid);
    if (entry == 0) {
        entry = luminelSurfaceEntry(behind + mat3(viewToWorld) * luminelStepOn(position), cameraInGrid);
    }
    if (entry == 0) {
        return LuminelBlock(vec3(0.0), 0.0, 0.0, 0.0);
    }
    vec3 worldNormal = mat3(viewToWorld) * normal;
    vec3 extent = abs(worldNormal);
    int face = worldNormal.y < 0.0 ? 0 : 1;
    if (extent.z >= extent.x && extent.z >= extent.y) {
        face = worldNormal.z < 0.0 ? 2 : 3;
    } else if (extent.x >= extent.y) {
        face = worldNormal.x < 0.0 ? 4 : 5;
    }
    vec4 color = luminelSurfacePaletteTexel(ivec2(entry, face));
    if (color.a <= 0.0) {
        return LuminelBlock(vec3(0.0), 0.0, 0.0, 0.0);
    }
    float contrast = (color.a * 255.0 - 1.0) / LUMINEL_SURFACE_CONTRAST_STEPS * LUMINEL_SURFACE_MOST_CONTRAST;
    return LuminelBlock(color.rgb, max(contrast, 0.0), luminelBlockCounts(known, scene), known);
}

// With LUMINEL_STAND_IN: both grids, the game's light with and without the blocks lights stand in for, read round a
// surface's face as the game's smooth lighting reads it, for stand_in.glsl's math, imported before this.
#ifdef LUMINEL_STAND_IN
// One corner as both grids light it: whole as luminelCornerLight gives it, rest the second grid's light darkened alike,
// both without the lightmap's flicker too, and rest with no sky light.
struct LuminelCornerLights {
    vec4 whole;
    vec3 wholeSteady;
    vec3 rest;
    vec3 restSteady;
    vec3 restSkyless;
};

// The mean light levels of a corner's four blocks, from their bytes.
vec2 luminelMeanLevels(float own, vec3 others) {
    vec3 blockLevels = floor(others / 16.0);
    float ownBlock = floor(own / 16.0);
    return vec2(dot(blockLevels, vec3(1.0)) + ownBlock, dot(others - blockLevels * 16.0, vec3(1.0))
        + own - ownBlock * 16.0) * 0.25;
}

// A corner with and without the stand-in blocks (each byte x the first grid's, y the second's), darkened alike: the
// first grid says which neighbors count as solid, as air only a stand-in block lit is dark in the second. With skyToo
// the second's light at sky level 0 too, else none.
LuminelCornerLights luminelCornerLights(vec2 own, vec2 beside, vec2 besideToo, vec2 across, bool skyToo) {
    vec3 others = vec3(beside.x, besideToo.x, across.x);
    vec3 given = step(vec3(0.5), others);
    float shade = luminelCornerShade(own.x, others, given);
    vec2 meanWhole = luminelMeanLevels(own.x, mix(vec3(own.x), others, given));
    vec2 meanRest = luminelMeanLevels(own.y, mix(vec3(own.y), vec3(beside.y, besideToo.y, across.y), given));
    vec3 restSkyless = vec3(0.0);
    if (skyToo) {
        restSkyless = luminelLightmapColor(vec2(meanRest.x, 0.0)) * shade;
    }
    return LuminelCornerLights(vec4(luminelLightmapColor(meanWhole) * shade, shade),
        luminelSteadyLightmapColor(meanWhole) * shade, luminelLightmapColor(meanRest) * shade,
        luminelSteadyLightmapColor(meanRest) * shade, restSkyless);
}

// The layer of air before a face as the first grid holds it, read once with both grids (luminelStandInLight): the
// face's own block from the camera's block, the steps across and down the face, where on it a place lies, the bytes
// of the rows below, at and above its own block, each before, at and after it across, and how its corners darken the
// light there.
struct LuminelFaceLayer {
    vec3 block;
    vec3 across;
    vec3 down;
    vec2 along;
    vec3 below;
    vec3 row;
    vec3 above;
    float shade;
};

// A corner's light, as luminelCornerLights' whole, with its blocks raised to at least a block light level: own's to
// ownRaised, the others' to othersRaised, a block holding no light taking own's; steady likewise without the
// lightmap's flicker. Darkened for the solid ones as the first grid says.
vec3 luminelRaisedCorner(float own, vec3 others, float ownRaised, vec3 othersRaised, out vec3 steady) {
    vec3 given = step(vec3(0.5), others);
    float shade = luminelCornerShade(own, others, given);
    vec3 taken = mix(vec3(own), others, given);
    vec3 raised = mix(vec3(ownRaised), othersRaised, given);
    float blockLevels = max(floor(own / 16.0), ownRaised) + dot(max(floor(taken / 16.0), raised), vec3(1.0));
    vec2 mean = vec2(blockLevels * 0.25, luminelMeanLevels(own, taken).y);
    steady = luminelSteadyLightmapColor(mean) * shade;
    return luminelLightmapColor(mean) * shade;
}

// The first grid's light on a face (LuminelGameLights' whole) with each of its layer's nine blocks raised to at least
// a block light level: raised's columns before, at and after the face's own block across, its rows below, at and
// above it; steady that light without the lightmap's flicker.
vec3 luminelRaisedWhole(LuminelFaceLayer layer, mat3 raised, out vec3 steady) {
    vec3 leastSteady;
    vec3 acrossSteady;
    vec3 downSteady;
    vec3 mostSteady;
    vec3 least = luminelRaisedCorner(layer.row.y, vec3(layer.row.x, layer.below.y, layer.below.x), raised[1][1],
        vec3(raised[0][1], raised[1][0], raised[0][0]), leastSteady);
    vec3 acrossCorner = luminelRaisedCorner(layer.row.y, vec3(layer.row.z, layer.below.y, layer.below.z),
        raised[1][1], vec3(raised[2][1], raised[1][0], raised[2][0]), acrossSteady);
    vec3 downCorner = luminelRaisedCorner(layer.row.y, vec3(layer.row.x, layer.above.y, layer.above.x),
        raised[1][1], vec3(raised[0][1], raised[1][2], raised[0][2]), downSteady);
    vec3 most = luminelRaisedCorner(layer.row.y, vec3(layer.row.z, layer.above.y, layer.above.z), raised[1][1],
        vec3(raised[2][1], raised[1][2], raised[2][2]), mostSteady);
    steady = mix(mix(leastSteady, acrossSteady, layer.along.x), mix(downSteady, mostSteady, layer.along.x),
        layer.along.y);
    return mix(mix(least, acrossCorner, layer.along.x), mix(downCorner, most, layer.along.x), layer.along.y);
}

// The sky light level of a block's byte in the second grid (y).
float luminelRestSkyLevel(vec2 bytes) {
    return bytes.y - floor(bytes.y / 16.0) * 16.0;
}

// The game's light on a pixel's surface from both grids, each texel read once: fromGrid as luminelGameLightAt gives it
// and steadyFromGrid its steady light, and the light with and without the stand-in blocks, darkened for solid
// neighbors but not the face's facing, so the scene times the second over the first is the pixel as the game would
// draw it without them; without withoutToo the second grid is not read, both being the first. With skyToo, sky is what
// the sky's light adds to the second, the lightmap's light at its sky level over its light at none, read only where one
// of the face's nine blocks holds sky light; else none. layer is the face's layer of air as read. Arguments as
// luminelGameLightAt's; beyond the grid both are the same and no sky's light is known.
LuminelGameLights luminelStandInLight(vec3 viewPosition, vec3 worldNormal, vec3 gridPlace, vec3 cameraInGrid,
    vec2 faceShades, bool withoutToo, bool skyToo, bool everyTexel, out vec3 sky, out vec3 steadyFromGrid,
    out LuminelFaceLayer layer) {
    float shade = luminelFaceShade(worldNormal, faceShades.x, faceShades.y);
    float near = luminelGameLightNear(viewPosition);
    sky = vec3(0.0);
    steadyFromGrid = vec3(0.0);
    layer = LuminelFaceLayer(vec3(0.0), vec3(0.0), vec3(0.0), vec2(0.0), vec3(0.0), vec3(0.0), vec3(0.0), 1.0);
    if (near <= 0.0) {
        return LuminelGameLights(vec4(vec3(0.0), shade), vec3(1.0), vec3(1.0), vec3(1.0), vec3(1.0));
    }
    vec3 place = luminelInGrid(gridPlace, cameraInGrid);
    ivec3 face;
    ivec3 across;
    ivec3 down;
    vec2 along;
    luminelFaceAt(place, worldNormal, face, across, down, along);
    vec3 belowRow = luminelGameLightRow(face - down, across, false, everyTexel);
    vec3 row = luminelGameLightRow(face, across, false, everyTexel);
    vec3 aboveRow = luminelGameLightRow(face + down, across, false, everyTexel);
    vec3 belowRest = belowRow;
    vec3 rowRest = row;
    vec3 aboveRest = aboveRow;
#ifdef LUMINEL_LIGHT_WITHOUT
    if (withoutToo) {
        belowRest = luminelGameLightRow(face - down, across, true, everyTexel);
        rowRest = luminelGameLightRow(face, across, true, everyTexel);
        aboveRest = luminelGameLightRow(face + down, across, true, everyTexel);
    }
#endif
    vec2 own = vec2(row.y, rowRest.y);
    vec2 before = vec2(row.x, rowRest.x);
    vec2 after = vec2(row.z, rowRest.z);
    vec2 below = vec2(belowRow.y, belowRest.y);
    vec2 above = vec2(aboveRow.y, aboveRest.y);
    vec2 leastBytes = vec2(belowRow.x, belowRest.x);
    vec2 acrossBytes = vec2(belowRow.z, belowRest.z);
    vec2 downBytes = vec2(aboveRow.x, aboveRest.x);
    vec2 mostBytes = vec2(aboveRow.z, aboveRest.z);
    float skyLevels = luminelRestSkyLevel(own) + luminelRestSkyLevel(before) + luminelRestSkyLevel(after)
        + luminelRestSkyLevel(below) + luminelRestSkyLevel(above) + luminelRestSkyLevel(leastBytes)
        + luminelRestSkyLevel(acrossBytes) + luminelRestSkyLevel(downBytes) + luminelRestSkyLevel(mostBytes);
    bool skyRead = skyToo && skyLevels > 0.0;
    LuminelCornerLights least = luminelCornerLights(own, before, below, leastBytes, skyRead);
    LuminelCornerLights acrossCorner = luminelCornerLights(own, after, below, acrossBytes, skyRead);
    LuminelCornerLights downCorner = luminelCornerLights(own, before, above, downBytes, skyRead);
    LuminelCornerLights most = luminelCornerLights(own, after, above, mostBytes, skyRead);
    vec4 whole = mix(mix(least.whole, acrossCorner.whole, along.x), mix(downCorner.whole, most.whole, along.x),
        along.y);
    vec3 wholeSteady = mix(mix(least.wholeSteady, acrossCorner.wholeSteady, along.x),
        mix(downCorner.wholeSteady, most.wholeSteady, along.x), along.y);
    vec3 rest = mix(mix(least.rest, acrossCorner.rest, along.x), mix(downCorner.rest, most.rest, along.x), along.y);
    vec3 restSteady = mix(mix(least.restSteady, acrossCorner.restSteady, along.x),
        mix(downCorner.restSteady, most.restSteady, along.x), along.y);
    layer = LuminelFaceLayer(vec3(face) - luminelInGrid(vec3(0.0), cameraInGrid), vec3(across), vec3(down), along,
        belowRow, row, aboveRow, whole.a);
    vec4 fromGrid = vec4(mix(vec3(0.0), whole.rgb / whole.a, near), shade * mix(1.0, whole.a, near));
    steadyFromGrid = mix(vec3(0.0), wholeSteady / whole.a, near);
    if (skyRead) {
        vec3 skyless = mix(mix(least.restSkyless, acrossCorner.restSkyless, along.x),
            mix(downCorner.restSkyless, most.restSkyless, along.x), along.y);
        sky = max(min(rest, whole.rgb) - skyless, vec3(0.0)) * near;
    }
    return LuminelGameLights(fromGrid, whole.rgb, mix(whole.rgb, min(rest, whole.rgb), near), wholeSteady,
        mix(wholeSteady, min(restSteady, wholeSteady), near));
}
#endif

// How far a pixel steps back against its normal to find its block, in blocks, or as far as the surface grid steps, for
// a thin model's face; on along the view ray it steps as that does (luminelStepOn).
const float LUMINEL_FACE_BLOCK_STEP = 1.0 / 16.0;

// The block a pixel's surface belongs to, from the camera's block, found so far behind it.
ivec3 luminelFaceBlock(vec3 position, vec3 normal, mat4 viewToWorld, vec3 cameraFraction, float behind) {
    vec3 place = luminelGridPlace(position, viewToWorld, cameraFraction);
    vec3 stepped = mat3(viewToWorld) * (luminelStepOn(position) - normal * behind);
    return ivec3(floor(place + stepped));
}

// The side of its block a face lies before, as luminelBlockColor numbers faces (down, up, north, south, west, east):
// the one its world normal turns from, along the normal's longest axis.
int luminelSideBehind(vec3 worldNormal) {
    vec3 extent = abs(worldNormal);
    if (extent.z >= extent.x && extent.z >= extent.y) {
        return worldNormal.z < 0.0 ? 3 : 2;
    }
    if (extent.x >= extent.y) {
        return worldNormal.x < 0.0 ? 5 : 4;
    }
    return worldNormal.y < 0.0 ? 1 : 0;
}
