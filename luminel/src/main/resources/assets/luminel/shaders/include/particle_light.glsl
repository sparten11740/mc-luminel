// The light Luminel's lights give a particle, the same on every version: each tree's particle vertex shader multiplies
// the particle's colour by the game's light from its lightmap with this added, as the game lights a particle by the
// light where it is, from every side (render.ParticleLights). Imported after game_light_grid.glsl, stand_in.glsl and
// light_blocks.glsl, with LUMINEL_STAND_IN and luminelLightmapColour defined.

// How far a particle's own block light stands above its block's for it to glow wholly, in levels: the least step its
// light takes, as a flame's or a spark's rises with its age. A glowing particle keeps its colour and takes no light.
const float LUMINEL_PARTICLE_GLOWS_BY = 1.0 / 16.0;
// The block light from which a particle past the game light's grid counts as glowing.
const float LUMINEL_PARTICLE_GLOWS_FAR = 15.0;

// How far a particle glows by its own light, 0 to 1: its block light, own, above that of the block at place, as
// luminelGridPlace gives it, from the grid near the camera, and past the grid by its block light alone.
float luminelParticleGlow(float own, vec3 place, vec3 view) {
    vec3 inGrid = place + intBitsToFloat(Frame[7].xyz) + float(LUMINEL_GAME_LIGHT_WINDOW * 4);
    float level = luminelGameLightLevels(luminelGameLightByte(ivec3(floor(inGrid)))).x;
    float byGrid = clamp((own - level) / LUMINEL_PARTICLE_GLOWS_BY, 0.0, 1.0);
    return mix(step(LUMINEL_PARTICLE_GLOWS_FAR, own), byGrid, luminelGameLightNear(view));
}

// A particle's lights as they are added: their sum and the sum of their fourth powers (luminelTogether); the game's
// light there from its lightmap (whole) and its block in the grids; and, once a light standing in is added
// (standsIn), the game's light without those lights' blocks (rest), the hue the blocks add there and what the lights
// deliver undimmed.
struct ParticleLit {
    vec3 sum;
    vec3 fourths;
    vec3 whole;
    ivec3 inGrid;
    bool standsIn;
    vec3 rest;
    vec4 gameHue;
    vec3 direct;
};

void addToParticle(vec3 lit, inout ParticleLit particle) {
    vec3 squared = lit * lit;
    particle.sum += lit;
    particle.fourths += squared * squared;
}

// Reads the game's light at a particle without the blocks lights stand in for, and the hue those blocks add: once, as
// its first light standing in is added.
void readStandIn(inout ParticleLit particle, vec3 view) {
    if (!particle.standsIn) {
        vec3 rest = luminelLightmapColour(luminelGameLightLevels(luminelGameLightBytes(particle.inGrid).y));
        particle.rest = mix(particle.whole, min(rest, particle.whole), luminelGameLightNear(view));
        particle.gameHue = luminelStandInGameHue(LuminelGameLights(vec4(0.0), particle.whole, particle.rest));
        particle.standsIn = true;
    }
}

// Adds one light of the lights' block to a particle, its own light times share. A light standing in is shaded once,
// shading being linear in the colour: what it delivers undimmed goes to replace its blocks' share, its own light shows
// in the colour it has there (luminelStandInColour), and how far it reaches goes to reach.
void addParticleLight(int light, vec3 view, LuminelVolumePlace at, int mayBeShadowed, float share,
    inout ParticleLit particle, inout LuminelStandInReach reach) {
    vec4 colour = Lights[light * 4 + 2];
    if (!luminelStandsIn(colour)) {
        addToParticle(shadeAroundPastBlocks(light, view, at, mayBeShadowed, vec4(colour.rgb * share, colour.w)),
            particle);
    } else {
        readStandIn(particle, view);
        vec3 delivered = shadeAroundPastBlocks(light, view, at, mayBeShadowed, vec4(vec3(share), colour.w));
        particle.direct += luminelStandInUndimmed(colour) * delivered * luminelStandInShare(colour);
        addToParticle(luminelStandInColour(colour, particle.gameHue) * delivered, particle);
        float reached = luminelStandInReached(view, Lights[light * 4], Lights[light * 4 + 1], colour,
            Lights[light * 4 + 3]);
        luminelReachStandIn(reach, colour, hueAt(light, luminelHue(colour.rgb), at, mayBeShadowed), reached);
    }
}

// The game's light on a particle with the blocks lights stand in for taken out as far as those lights replace it and
// the rest given back in their colour (luminelStandInBase).
vec3 particleStandInBase(ParticleLit particle, LuminelStandInReach reach) {
    LuminelGameLights gameLight = LuminelGameLights(vec4(0.0), particle.whole, particle.rest);
    vec4 tint = LUMINEL_NO_TINT;
    if (luminelBrightest(particle.direct) < luminelStandInEnough(gameLight, 1.0)) {
        tint = luminelStandInTint(reach, particle.gameHue);
    }
    return luminelStandInBase(particle.whole, gameLight, 1.0, particle.direct, tint);
}

// A place from the camera the lights' blocks were written for, along the world's axes, in that frame's view space: for
// a particle drawn before the lights' pass, as from 26.1, which reads the blocks of the frame before.
vec3 luminelParticleView(vec3 fromCamera) {
    return transpose(mat3(intBitsToFloat(Frame[2].xyz), intBitsToFloat(Frame[3].xyz), intBitsToFloat(Frame[4].xyz)))
        * fromCamera;
}

// The colour a particle's vertex colour is multiplied by: gameLight, the game's light from its lightmap, with the
// lights reaching the vertex added together as the light shader adds them, no channel past white, and fewer of them
// as the particle glows by its own light (ownLight, its block light level). fromCamera is the vertex's place from the
// camera along the world's axes, view the same in view space.
vec4 luminelParticleLight(vec4 gameLight, vec3 fromCamera, vec3 view, float ownLight) {
    mat4 viewToWorld = mat4(intBitsToFloat(Frame[2]), intBitsToFloat(Frame[3]), intBitsToFloat(Frame[4]),
        intBitsToFloat(Frame[5]));
    vec3 cameraFraction = intBitsToFloat(Frame[6].xyz);
    LuminelVolumePlace at = luminelVolumePlace(view, vec3(0.0), viewToWorld, cameraFraction);
    int mayBeShadowed = Frame[1].y != 0 ? luminelMayBeShadowed(at, Frame[11], Frame[1].w) : 0;
    vec3 place = fromCamera + cameraFraction;
    ivec3 inGrid = ivec3(floor(place + intBitsToFloat(Frame[7].xyz) + float(LUMINEL_GAME_LIGHT_WINDOW * 4)));
    ParticleLit particle = ParticleLit(vec3(0.0), vec3(0.0), gameLight.rgb, inGrid, false, gameLight.rgb, vec4(0.0),
        vec3(0.0));
    LuminelStandInReach reach = luminelNoStandInReach();
    ivec2 listed = ivec2(0);
    if (luminelInSlopes(view, intBitsToFloat(Frame[9]))) {
        int tile = luminelTile(view, intBitsToFloat(Frame[8]), Frame[10].xy);
        listed = luminelTileList(texelFetch(TileSampler, luminelTileTexel(tile), 0), Frame[10].w);
    }
    for (int light = 0; light < Frame[10].z; light++) {
        addParticleLight(light, view, at, mayBeShadowed, 1.0, particle, reach);
    }
    for (int entry = listed.x; entry < listed.y; entry++) {
        addParticleLight(listedLight(entry), view, at, mayBeShadowed, 1.0, particle, reach);
    }
    float glow = luminelParticleGlow(ownLight, place, view);
    vec3 base = gameLight.rgb;
    if (particle.standsIn) {
        // Lights standing in take their blocks' warm share of the particle's light over, as they do a surface's.
        base = mix(particleStandInBase(particle, reach), base, glow);
    }
    vec3 lights = luminelTogether(particle.sum, particle.fourths) * (1.0 - glow);
    return vec4(min(base + lights, vec3(1.0)), gameLight.a);
}
