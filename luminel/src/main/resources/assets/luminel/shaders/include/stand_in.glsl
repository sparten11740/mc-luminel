// The stand-in maths, the same on every version: the game's light with and without the blocks lights stand in for
// (render.StandIns), and how those lights take their blocks' warm share of it over, giving the rest back in their
// colour, for the light shader's stand-in variant and the particle and hand shaders alike, and the game's light for the
// sky path's. Imported after game_light_grid.glsl, with LUMINEL_STAND_IN defined and luminelGameLightWithoutTexel with
// LUMINEL_LIGHT_WITHOUT (light_inputs.glsl).
#ifdef LUMINEL_STAND_IN
// The least a channel of the stand-in blocks' game light counts against its brightest when its warm hue is taken out:
// the lightmap's block light is weak in blue, and a channel cannot be grown from nothing.
const float LUMINEL_STAND_IN_LEAST_HUE = 0.3;

// The game's light on a pixel's surface from both grids: fromGrid as luminelGameLightAt gives it for no light, the
// light with the stand-in blocks (whole) and without them (rest), and both without the lightmap's flicker (steady,
// steadyRest).
struct LuminelGameLights {
    vec4 fromGrid;
    vec3 whole;
    vec3 rest;
    vec3 steady;
    vec3 steadyRest;
};

#ifdef LUMINEL_LIGHT_WITHOUT
// A block's byte in the second grid alone: a point lit from every side (particle_light.glsl) needs no other.
float luminelGameLightWithoutByte(ivec3 block) {
    ivec3 place = luminelGameLightPlace(block);
    return luminelGameLightLane(luminelGameLightWithoutTexel(place.xy), place.z);
}
#endif

// How far a light standing in recolours its blocks' game light at a position distanceSquared from its stretch,
// whatever stands between or faces: wholly where those blocks may give light, its reach being their level
// (Light.reachOfLevel), fading over the last level; within its cone, as far as it stands in (share), however dim
// (luminelStandInTint gives that light back at its strength). No tuning knob: what is left is the light's own out to
// its reach, and stopping short of it leaves a warm band before the dark (docs/plan.md 5, the hall play test).
float luminelStandInReachedAt(vec3 position, float distanceSquared, vec4 first, vec4 second, float share,
    vec4 facing) {
    return clamp(first.w - sqrt(distanceSquared), 0.0, 1.0) * share
        * luminelConeShare(position, first, second, facing);
}

// luminelStandInReachedAt as far as the light stands in now (luminelStandInShare), the distance found from the
// position.
float luminelStandInReached(vec3 position, vec4 first, vec4 second, vec4 colour, vec4 facing) {
    vec3 toLight = luminelNearestOnStretch(position, first.xyz, second.xyz) - position;
    return luminelStandInReachedAt(position, dot(toLight, toLight), first, second, luminelStandInShare(colour),
        facing);
}

// How much more a light's hue counts, among the lights standing in at a place, for each light level more of the game's
// light its blocks give there: the game's light comes from its brightest source, so the nearest wins, blending over
// about a block where two give alike.
const float LUMINEL_STAND_IN_PROVENANCE = 2.0;
// The most light levels a place's game light counts as coming from one light, so the weights stay finite.
const float LUMINEL_STAND_IN_MOST_LEVELS = 32.0;
// How many light levels the game's light from a light hidden at a place loses on its way round to it, as against one
// seen there: four blocks of detour.
const float LUMINEL_STAND_IN_HIDDEN_LEVELS = 4.0;

// How far the game's light at a position comes from a standing-in light's blocks, to weigh its hue against the others':
// its reach is its blocks' light level (Light.reachOfLevel), falling a level a block, so its blocks give about its
// reach less its distance there, less a detour where blocks hide it (seen, its share seen there); none past its reach,
// where it recolours nothing either.
float luminelStandInProvenanceAt(float distanceSquared, float reach, float seen) {
    float levels = clamp(reach - sqrt(distanceSquared), 0.0, LUMINEL_STAND_IN_MOST_LEVELS);
    return exp2(LUMINEL_STAND_IN_PROVENANCE * (levels - (1.0 - seen) * LUMINEL_STAND_IN_HIDDEN_LEVELS));
}

// luminelStandInProvenanceAt, the distance found from the position.
float luminelStandInProvenance(vec3 position, vec4 first, vec4 second, float seen) {
    vec3 toLight = luminelNearestOnStretch(position, first.xyz, second.xyz) - position;
    return luminelStandInProvenanceAt(dot(toLight, toLight), first.w, seen);
}

float luminelBrightest(vec3 colour) {
    return max(max(colour.r, colour.g), colour.b);
}

// A colour full in its brightest channel; black stays black.
vec3 luminelHue(vec3 colour) {
    return colour / max(luminelBrightest(colour), 1e-4);
}

// The least strength a standing-in light's colour is divided by to take it to full strength: a byte's.
const float LUMINEL_STAND_IN_LEAST_STRENGTH = 1.0 / 255.0;

// A standing-in light's colour at a place as at full strength or past it and faded in whole: what it delivers so, times
// its share, which carries its fade, replaces its blocks' share of the game's light as far as it would undimmed
// (luminelStandInBase), its fade counted once, as in what it gives back.
vec3 luminelStandInUndimmed(vec4 colour) {
    return colour.rgb / (max(luminelStandInStrength(colour), LUMINEL_STAND_IN_LEAST_STRENGTH)
        * luminelStandInFade(colour));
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

// How far the lights standing in reach a place, summed as each is added: their hues, each by its strength times how
// far it reaches times how far the game's light there is its blocks', those hue weights, how far the hues are the
// game's block light's, the same weights without the strengths, and the share of their blocks' game light none
// recolours.
struct LuminelStandInReach {
    vec3 tint;
    float hueWeight;
    float like;
    float weight;
    float unrecoloured;
};

LuminelStandInReach luminelNoStandInReach() {
    return LuminelStandInReach(vec3(0.0), 0.0, 0.0, 0.0, 1.0);
}

// Adds a light standing in to the sums: colour its colour vec4, hue its hue at the place (luminelHue, turned by any
// glass), reached how far it reaches there (luminelStandInReached), provenance how far the game's light there is its
// blocks' (luminelStandInProvenance).
void luminelReachStandIn(inout LuminelStandInReach sum, vec4 colour, vec3 hue, float reached, float provenance) {
    float weight = reached * provenance;
    float hueWeight = luminelStandInStrength(colour) * weight;
    sum.tint += hue * hueWeight;
    sum.hueWeight += hueWeight;
    sum.like += luminelLikeGameLight(hue) * hueWeight;
    sum.weight += weight;
    sum.unrecoloured *= 1.0 - reached;
}

// A tint (luminelStandInTint) that recolours nothing.
const vec4 LUMINEL_NO_TINT = vec4(1.0, 1.0, 1.0, 0.0);

// The colour the lights summed turn what is left of their blocks' share to (xyz) and how far (w), for
// luminelStandInBase: the hue of the lights whose blocks give the game's light there, at their strength, so a dimmed
// light gives that share back as much dimmer.
vec4 luminelStandInTint(LuminelStandInReach sum, vec4 gameHue) {
    if (sum.weight <= 0.0) {
        return LUMINEL_NO_TINT;
    }
    float hueWeight = max(sum.hueWeight, 1e-6);
    return vec4(luminelStandInHue(sum.tint / hueWeight, sum.like / hueWeight, gameHue) * (sum.hueWeight / sum.weight),
        1.0 - sum.unrecoloured);
}

// A stand-in light's colour (rgb) at a pixel as far as it stands in (share): its strength in the hue
// luminelStandInHue gives.
vec3 luminelStandInColourAt(vec3 rgb, float share, vec4 gameHue) {
    vec3 hue = luminelHue(rgb);
    return luminelBrightest(rgb) * luminelStandInHue(hue, luminelLikeGameLight(hue) * share, gameHue);
}

// A stand-in light's colour at a pixel as it stands in now (luminelStandInShare).
vec3 luminelStandInColour(vec4 colour, vec4 gameHue) {
    return luminelStandInColourAt(colour.rgb, luminelStandInShare(colour), gameHue);
}

// A standing-in light's colour at a place faded in whole, at its strength: its colour carries its fade.
vec3 luminelStandInWhole(vec4 colour) {
    return colour.rgb / luminelStandInFade(colour);
}

// The brightest channel of the stand-in blocks' share of the game's light without its flicker, which what the lights
// deliver is judged against, so a light as strong as its blocks' light replaces it however that light flickers.
float luminelSteadyShare(LuminelGameLights gameLight) {
    return max(luminelBrightest(max(gameLight.steady - gameLight.steadyRest, vec3(0.0))),
        LUMINEL_SURFACE_LEAST_LIGHT);
}

// How far the stand-in lights replace their blocks' share of the game's light at a pixel, 0 to 1, where what they give
// back is added as it is, as to a particle or the hand: what they deliver undimmed (direct, before the surface's
// colour, shadows counted) against that share (luminelSteadyShare); 1 with no share to replace.
float luminelStandInReplaced(LuminelGameLights gameLight, float faceShade, vec3 direct) {
    float brightest = luminelBrightest(max(gameLight.whole - gameLight.rest, vec3(0.0)));
    return brightest <= LUMINEL_SURFACE_LEAST_LIGHT ? 1.0
        : clamp(luminelBrightest(direct) / (luminelSteadyShare(gameLight) * faceShade), 0.0, 1.0);
}

// luminelStandInReplaced where what the lights give back is screened over what is left of the scene and grown by the
// headroom boost, as on a surface (luminelHeadroomBoost), channel by channel: the share r taken out is what the lights
// give back over the rest, r = d (1 + b l)(1 - l), l = s - p r, with d their delivery against the share in its
// brightest channel (luminelSteadyShare), s the scene, p the blocks' part of it and b the boost, solved as a quadratic
// in r; 1 in a channel
// with no share. Where d far outgives the share the linear term turns negative and the stable form subtracts, losing
// little, as 4ac grows with d as that term's square does; r there passes 1 and is held.
vec3 luminelStandInScreenedReplaced(vec3 scene, LuminelGameLights gameLight, float faceShade, vec3 direct) {
    vec3 share = max(gameLight.whole - gameLight.rest, vec3(0.0));
    float brightest = luminelBrightest(share);
    if (brightest <= LUMINEL_SURFACE_LEAST_LIGHT) {
        return vec3(1.0);
    }
    vec3 p = scene * clamp(share / max(gameLight.whole, vec3(LUMINEL_SURFACE_LEAST_LIGHT)), 0.0, 1.0);
    float d = luminelBrightest(direct) / (luminelSteadyShare(gameLight) * faceShade);
    float b = LUMINEL_HEADROOM_BOOST;
    vec3 linear = 1.0 - d * p * (1.0 - b + 2.0 * b * scene);
    vec3 constant = d * (1.0 + b * scene) * (1.0 - scene);
    vec3 root = sqrt(linear * linear + 4.0 * d * b * p * p * constant);
    vec3 replaced = clamp(2.0 * constant / max(linear + root, vec3(1e-6)), 0.0, 1.0);
    return mix(vec3(1.0), replaced, step(vec3(LUMINEL_SURFACE_LEAST_LIGHT), share));
}

// The least of the stand-in blocks' share of a pixel, in its brightest channel, that the lights may leave and have it
// recoloured (luminelStandInTint): turned by at most 1 / LUMINEL_STAND_IN_LEAST_HUE, less moves no channel a byte.
const float LUMINEL_STAND_IN_LEFT_LEAST = LUMINEL_SURFACE_LEAST_LIGHT * LUMINEL_STAND_IN_LEAST_HUE;

// What the lights leave of the stand-in blocks' share of a pixel, replacing it as far as replaced says, in its
// brightest channel (luminelStandInBase).
float luminelStandInLeft(vec3 scene, LuminelGameLights gameLight, vec3 replaced) {
    vec3 share = max(gameLight.whole - gameLight.rest, vec3(0.0));
    return luminelBrightest(scene * clamp(share / max(gameLight.whole, vec3(LUMINEL_SURFACE_LEAST_LIGHT)), 0.0, 1.0)
        * (1.0 - replaced));
}

// The scene at a pixel with the stand-in blocks' game light changed for their lights'. The blocks' share of the picture
// is cut as far as the lights replace it (luminelStandInReplaced, luminelStandInScreenedReplaced), so a light as
// strong as its block's game light replaces it and a weaker one takes out only what it gives back. The rest of the
// share turns from warm white to tint's colour as far as its w says (luminelStandInTint), so the block's light round
// corners is the light's colour too, as dim as the light. A pixel brighter than the game's light explains glows by
// its own and is kept, judged by that light without its flicker, so the judgement holds still (luminelGlows).
vec3 luminelStandInBase(vec3 scene, LuminelGameLights gameLight, float faceShade, vec3 replaced, vec4 tint) {
    vec3 share = max(gameLight.whole - gameLight.rest, vec3(0.0));
    float brightest = luminelBrightest(share);
    if (brightest <= LUMINEL_SURFACE_LEAST_LIGHT) {
        return scene;
    }
    vec3 blocksPart = scene * clamp(share / max(gameLight.whole, vec3(LUMINEL_SURFACE_LEAST_LIGHT)), 0.0, 1.0);
    vec3 warm = max(share / brightest, vec3(LUMINEL_STAND_IN_LEAST_HUE));
    vec3 recolour = mix(vec3(1.0), tint.rgb / warm, tint.a);
    vec3 relit = clamp(scene - blocksPart + blocksPart * (1.0 - replaced) * recolour, 0.0, 1.0);
    return mix(relit, scene, luminelGlows(scene, gameLight.steady * faceShade));
}

#endif
