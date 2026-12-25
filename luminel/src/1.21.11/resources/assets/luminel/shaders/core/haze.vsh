#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

// Places the quads of the lights' beams in the air (luminel:haze_quad.glsl) through the game's projection, view bobbing
// included, for each of their passes.

#moj_import <luminel:lighting.glsl>

layout(std140) uniform Projection {
    mat4 ProjMat;
};

#moj_import <luminel:haze_quad.glsl>

//? if <26.3 {
flat out mat4 inverseProjection;
//?} else {
/*layout(location = 0) flat out mat4 inverseProjection;
*///?}

void main() {
    //? if <26.3 {
    int vertex = gl_VertexID;
    //?} else
    /*int vertex = gl_VertexIndex;*/
    inverseProjection = luminelHazeView(vertex, ProjMat);
    gl_Position = luminelHazeCorner(vertex, ProjMat);
}
