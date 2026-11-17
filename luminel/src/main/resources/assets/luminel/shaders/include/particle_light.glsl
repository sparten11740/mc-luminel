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

// A particle's lights as they are added: their sum and the sum of their fourth powers (luminelTogether); and of those
// standing in for their blocks' game light, whether any reaches it, what they deliver, and, as the light shader's
// stand-in variant sums them, each hue by how far it reaches, the weights' sum, the share of the blocks' light none
// recolours and how far the hues are the game's block light's.
struct ParticleLit {
    vec3 sum;
    vec3 fourths;
    bool standsIn;
    vec3 direct;
    vec3 tint;
    float weight;
    float like;
    float unrecoloured;
};

// One light's colour reaching a particle at a view-space position, from every side, dimmed by its shadows.
vec3 particleShade(int light, vec3 view, LuminelVolumePlace at, int mayBeShadowed, vec4 colour) {
    vec3 lit = luminelShadeAround(view, Lights[light * 4], Lights[light * 4 + 1], colour, Lights[light * 4 + 3]);
    if (max(max(lit.r, lit.g), lit.b) > 0.0) {
        lit *= seenPastBlocks(light, at, mayBeShadowed, lit);
    }
    return lit;
}

void addToParticle(vec3 lit, inout ParticleLit particle) {
    vec3 squared = lit * lit;
    particle.sum += lit;
    particle.fourths += squared * squared;
}

// Adds one light of the lights' block to a particle; a light standing in only to the stand-in sums, as its own colour
// waits on its blocks' game light (addStandInToParticle).
void addParticleLight(int light, vec3 view, LuminelVolumePlace at, int mayBeShadowed, inout ParticleLit particle) {
    vec4 colour = Lights[light * 4 + 2];
    if (!luminelStandsIn(colour)) {
        addToParticle(particleShade(light, view, at, mayBeShadowed, colour), particle);
    } else {
        float reached = luminelStandInReached(view, Lights[light * 4], Lights[light * 4 + 1], colour,
            Lights[light * 4 + 3]);
        vec3 hue = colour.rgb / max(luminelBrightest(colour.rgb), 1e-4);
        particle.standsIn = particle.standsIn || reached > 0.0;
        particle.direct += particleShade(light, view, at, mayBeShadowed, colour) * luminelStandInShare(colour);
        particle.tint += hue * reached;
        particle.weight += reached;
        particle.like += luminelLikeGameLight(hue) * reached;
        particle.unrecoloured *= 1.0 - reached;
    }
}

// Adds one light standing in to a particle, in the colour it shows there (luminelStandInColour).
void addStandInToParticle(int light, vec3 view, LuminelVolumePlace at, int mayBeShadowed, vec4 gameHue,
    inout ParticleLit particle) {
    vec4 colour = Lights[light * 4 + 2];
    if (luminelStandsIn(colour)) {
        vec3 shown = luminelStandInColour(colour, gameHue);
        addToParticle(particleShade(light, view, at, mayBeShadowed, vec4(shown, colour.w)), particle);
    }
}

// The game's light on a particle with the blocks lights stand in for taken out as far as those lights replace it and
// the rest turned to their colour (luminelStandInBase), whole its light from its lightmap and inGrid its block in the
// grids; gameHue is given the hue those blocks add.
vec3 particleStandInBase(vec3 whole, ivec3 inGrid, vec3 view, ParticleLit particle, out vec4 gameHue) {
    vec3 rest = luminelLightmapColour(luminelGameLightLevels(luminelGameLightBytes(inGrid).y));
    LuminelGameLights gameLight = LuminelGameLights(vec4(0.0), whole,
        mix(whole, min(rest, whole), luminelGameLightNear(view)));
    gameHue = luminelStandInGameHue(gameLight);
    vec3 tint = vec3(1.0);
    float recoloured = 0.0;
    if (luminelBrightest(particle.direct) < luminelStandInEnough(gameLight, 1.0) && particle.weight > 0.0) {
        tint = luminelStandInHue(particle.tint / particle.weight, particle.like / particle.weight, gameHue);
        recoloured = 1.0 - particle.unrecoloured;
    }
    return luminelStandInBase(whole, gameLight, 1.0, particle.direct, tint, recoloured);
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
    ParticleLit particle = ParticleLit(vec3(0.0), vec3(0.0), false, vec3(0.0), vec3(0.0), 0.0, 0.0, 1.0);
    ivec2 listed = ivec2(0);
    if (luminelInSlopes(view, intBitsToFloat(Frame[9]))) {
        int tile = luminelTile(view, intBitsToFloat(Frame[8]), Frame[10].xy);
        listed = luminelTileList(texelFetch(TileSampler, luminelTileTexel(tile), 0), Frame[10].w);
    }
    for (int light = 0; light < Frame[10].z; light++) {
        addParticleLight(light, view, at, mayBeShadowed, particle);
    }
    for (int entry = listed.x; entry < listed.y; entry++) {
        addParticleLight(listedLight(entry), view, at, mayBeShadowed, particle);
    }
    vec3 place = fromCamera + cameraFraction;
    float glow = luminelParticleGlow(ownLight, place, view);
    vec3 base = gameLight.rgb;
    if (particle.standsIn) {
        // Lights standing in take their blocks' warm share of the particle's light over, as they do a surface's.
        vec4 gameHue;
        ivec3 inGrid = ivec3(floor(place + intBitsToFloat(Frame[7].xyz) + float(LUMINEL_GAME_LIGHT_WINDOW * 4)));
        base = mix(particleStandInBase(gameLight.rgb, inGrid, view, particle, gameHue), base, glow);
        for (int light = 0; light < Frame[10].z; light++) {
            addStandInToParticle(light, view, at, mayBeShadowed, gameHue, particle);
        }
        for (int entry = listed.x; entry < listed.y; entry++) {
            addStandInToParticle(listedLight(entry), view, at, mayBeShadowed, gameHue, particle);
        }
    }
    vec3 lights = luminelTogether(particle.sum, particle.fourths) * (1.0 - glow);
    return vec4(min(base + lights, vec3(1.0)), gameLight.a);
}
