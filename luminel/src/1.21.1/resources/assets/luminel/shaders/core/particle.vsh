#version 330

// The game's particle vertex shader on 1.21.1 with Luminel's lights added to each particle's light
// (luminel:particle_light.glsl), which the game's own particle fragment shader follows, or for pieces of blocks and
// items piece.fsh, which alone reads the last two outputs (render.ParticleLights).

#define LUMINEL_STAND_IN
#define PARTIAL_VOLUMES
#define WRAPPING_VOLUMES

#moj_import <fog.glsl>
#moj_import <luminel:depth_lights_room.glsl>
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
    return texelFetch(Sampler2, ivec2(levels), 0).rgb;
}

vec3 luminelSteadyLightmapColor(vec2 levels) {
    return texelFetch(SteadyLightmapSampler, ivec2(levels), 0).rgb;
}

#moj_import <luminel:particle_light.glsl>

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in ivec2 UV2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out float vertexDistance;
out vec2 texCoord0;
out vec4 vertexColor;
// The light past white, and the particle's own color with the brightest channel of the game's light on it.
out vec3 pastWhite;
out vec4 pieceColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    //? if >=1.21.1 {
    vertexDistance = fog_distance(Position, FogShape);
    //?} else
    /*vertexDistance = fog_distance(ModelViewMat, Position, FogShape);*/
    texCoord0 = UV0;
    vec3 view = (ModelViewMat * vec4(Position, 1.0)).xyz;
    vec3 steadyLight = texelFetch(SteadyLightmapSampler, UV2 / 16, 0).rgb;
    vertexColor = Color * luminelParticleLight(texelFetch(Sampler2, UV2 / 16, 0), steadyLight, Position, view,
        float(UV2.x) / float(LUMINEL_LIGHT_LEVELS), pastWhite);
    pieceColor = vec4(Color.rgb, luminelBrightest(steadyLight));
}
