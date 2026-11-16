#version 330

#moj_import <luminel:lighting.glsl>

// The one quad every light is drawn with, over the part of the screen the lights reach: its corners from the quad's
// block, as the CPU worked it out, through the game's own projection, so the view bobbing moves the quad with its
// lights. The projection's inverse goes on to the light shader unchanged across the quad.

// The game's own projection of the level, view bobbing and screen effects included, as its shaders name it.
layout(std140) uniform Projection {
    mat4 ProjMat;
};

layout(std140) uniform LuminelQuad {
    // The quad's two vec4s, packed as luminel:lighting.glsl says.
    vec4 Quad[2];
};

flat out mat4 inverseProjection;

void main() {
    gl_Position = luminelQuadCorner(gl_VertexID, Quad[0], Quad[1], ProjMat);
    inverseProjection = inverse(ProjMat);
}
