#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

// The game's particle vertex shader with Luminel's lights added to each particle's light (luminel:particle_light.glsl),
// which the game's own particle fragment shader follows in Luminel's particle pipelines (render.ParticleLights), or
// piece.fsh where the pipeline defines PIECES. It defines MAX_LIGHTS too, and BEFORE_LIGHTS for opaque particles drawn
// before the lights' pass (from 26.1, or under Iris without a pack); on 26.3 Stonecutter renames the imports to
// #include. No import may stand inside a `//? if` block here: the game expands an import even in a comment.

#define LUMINEL_STAND_IN

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <luminel:lighting.glsl>
#moj_import <luminel:light_inputs.glsl>
#moj_import <luminel:occlusion.glsl>
#moj_import <luminel:game_light_grid.glsl>
#moj_import <luminel:stand_in.glsl>
#moj_import <luminel:light_blocks.glsl>

uniform sampler2D Sampler2;
// The game's lightmap without its block light's flicker (render.SteadyLightmap).
uniform sampler2D SteadyLightmapSampler;

// The game's lightmap at block and sky light levels, as the game's own particle shader reads it; both lightmaps are
// read so.
vec3 luminelLightmapColor(vec2 levels) {
    //? if <26.1 {
    return texelFetch(Sampler2, ivec2(levels), 0).rgb;
    //?} else
    /*return texture(Sampler2, clamp((levels + 0.5) / 16.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0))).rgb;*/
}

vec3 luminelSteadyLightmapColor(vec2 levels) {
    //? if <26.1 {
    return texelFetch(SteadyLightmapSampler, ivec2(levels), 0).rgb;
    //?} else
    /*return texture(SteadyLightmapSampler, clamp((levels + 0.5) / 16.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0))).rgb;*/
}

#moj_import <luminel:particle_light.glsl>

//? if <26.3 {
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in ivec2 UV2;
//?} else {
/*layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;
layout(location = 3) in ivec2 UV2;
*///?}

#ifdef BEFORE_LIGHTS
layout(std140) uniform LuminelParticleCamera {
    // xyz this frame's camera from the camera the lights' blocks, the frame before's, were written for, in blocks.
    vec4 ParticleCamera;
};
#endif

//? if <26.3 {
out float sphericalVertexDistance;
out float cylindricalVertexDistance;
out vec2 texCoord0;
out vec4 vertexColor;
//?} else {
/*layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec2 texCoord0;
layout(location = 3) out vec4 vertexColor;
*///?}
#ifdef PIECES
// The light past white, and the particle's own color with the brightest channel of the game's light on it.
//? if <26.3 {
out vec3 pastWhite;
out vec4 pieceColor;
//?} else {
/*layout(location = 4) out vec3 pastWhite;
layout(location = 5) out vec4 pieceColor;
*///?}
#endif

// The game's light on the particle from its lightmap, and from the steady one.
vec4 gameLight() {
    return vec4(luminelLightmapColor(vec2(UV2) / float(LUMINEL_LIGHT_LEVELS)), 1.0);
}

vec3 steadyGameLight() {
    return luminelSteadyLightmapColor(vec2(UV2) / float(LUMINEL_LIGHT_LEVELS));
}

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    texCoord0 = UV0;
    float ownLight = float(UV2.x) / float(LUMINEL_LIGHT_LEVELS);
    vec3 past;
#ifdef BEFORE_LIGHTS
    // Lit by the frame before's lights, from its camera, and marked so that this frame's pass leaves it alone.
    vec3 fromLights = Position + ParticleCamera.xyz;
    vertexColor = Color * luminelParticleLight(gameLight(), steadyGameLight(), fromLights,
        luminelParticleView(fromLights), ownLight, past);
    vertexColor.a = vertexColor.a < 0.1 ? vertexColor.a : LUMINEL_PARTICLE_MARK;
#else
    vec3 view = (ModelViewMat * vec4(Position, 1.0)).xyz;
    vertexColor = Color * luminelParticleLight(gameLight(), steadyGameLight(), Position, view, ownLight, past);
#endif
#ifdef PIECES
    pastWhite = past;
    pieceColor = vec4(Color.rgb, luminelBrightest(steadyGameLight()));
#endif
}
