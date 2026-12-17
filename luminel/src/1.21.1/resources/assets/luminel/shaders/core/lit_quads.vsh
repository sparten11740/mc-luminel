#version 330

// Mods' quads on 1.21.1 (render.DepthLights.drawQuads), placed and fogged as the game's lightning is.

#moj_import <fog.glsl>

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out float vertexDistance;
out vec2 texCoord0;
out vec4 vertexColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    //? if >=1.21.1 {
    vertexDistance = fog_distance(Position, FogShape);
    //?} else
    /*vertexDistance = fog_distance(ModelViewMat, Position, FogShape);*/
    texCoord0 = UV0;
    vertexColor = Color;
}
