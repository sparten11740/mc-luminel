#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

#moj_import <luminel:lighting.glsl>

// The one quad every light is drawn with, over the part of the screen the lights reach: its corners from the quad's
// block, as the CPU worked it out, through the game's own projection, so the view bobbing moves the quad with its
// lights. The projection's inverse goes on to the light shader unchanged across the quad.

// The game's own projection of the level, view bobbing and screen effects included, as its shaders name it. No import
// stands inside a `//? if` block here: the game expands an import even in a comment.
layout(std140) uniform Projection {
    mat4 ProjMat;
};

layout(std140) uniform LuminelQuad {
    // The quad's two vec4s, packed as luminel:lighting.glsl says.
    vec4 Quad[2];
};

//? if <26.3 {
flat out mat4 inverseProjection;
//?} else
/*layout(location = 0) flat out mat4 inverseProjection;*/

void main() {
    //? if <26.3 {
    gl_Position = luminelQuadCorner(gl_VertexID, Quad[0], Quad[1], ProjMat);
    //?} else
    /*gl_Position = luminelQuadCorner(gl_VertexIndex, Quad[0], Quad[1], ProjMat);*/
    inverseProjection = inverse(ProjMat);
}
