#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:projection.glsl>
#include <luminel:lighting.glsl>

// The one quad every light is drawn with, over the part of the screen the lights reach: its corners from the quad's
// block, as the CPU worked it out, through the game's own projection, so the view bobbing moves the quad with its
// lights. The projection's inverse goes on to the light shader unchanged across the quad.

layout(std140) uniform LuminelQuad {
    // The quad's two vec4s, packed as luminel:lighting.glsl says.
    vec4 Quad[2];
};

layout(location = 0) flat out mat4 inverseProjection;

void main() {
    gl_Position = luminelQuadCorner(gl_VertexIndex, Quad[0], Quad[1], ProjMat);
    inverseProjection = inverse(ProjMat);
}
