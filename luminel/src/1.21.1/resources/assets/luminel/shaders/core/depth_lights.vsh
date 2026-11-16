#version 330

#moj_import <luminel:lighting.glsl>

// The depth renderer's vertex shader on 1.21.1: the one quad every light is drawn with, over the part of the screen
// the lights reach, drawn from no vertices at all: its corners from the quad's block, as the CPU worked it out,
// through the game's projection, so the view bobbing moves the quad with its lights. The projection's inverse goes on
// to the light shader unchanged across the quad.

// The game's projection of the level, view bobbing and screen effects included, as its shaders name it.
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
