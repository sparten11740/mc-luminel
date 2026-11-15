#version 330 compatibility
// Everything the game lights by its lightmap (terrain, entities, block entities, the hand, water, particles): texture,
// colour, lightmap coordinates, and the position and normal Luminel's light needs, relative to the camera in world
// axes.

uniform mat4 gbufferModelViewInverse;

out vec2 texcoord;
out vec2 lightcoord;
out vec4 tint;
out vec3 playerPos;
out vec3 worldNormal;

void main() {
    gl_Position = ftransform();
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lightcoord = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    tint = gl_Color;
    playerPos = (gbufferModelViewInverse * (gl_ModelViewMatrix * gl_Vertex)).xyz;
    worldNormal = mat3(gbufferModelViewInverse) * normalize(gl_NormalMatrix * gl_Normal);
}
