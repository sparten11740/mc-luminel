#version 330

#moj_import <luminel:lighting.glsl>

// The depth renderer's vertex shader on 1.21.1: the one quad every light is drawn with, from no vertices, its corners
// from the quad's block through the game's projection, so view bobbing moves it with the lights.

// The game's projection of the level, view bobbing included, by the name the game sets it under.
uniform mat4 ProjMat;

layout(std140) uniform LuminelQuad {
    // The quad's two vec4s, packed as luminel:lighting.glsl says.
    vec4 Quad[2];
};

flat out mat4 inverseProjection;

void main() {
    gl_Position = luminelQuadCorner(gl_VertexID, Quad[0], Quad[1], ProjMat);
    inverseProjection = inverse(ProjMat);
}
