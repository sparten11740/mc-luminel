#version 330
#extension GL_ARB_separate_shader_objects : require

// Fills the picture's alpha, or by its pipeline's blend empties it (render.HazeDraws), from 26.3.

layout(location = 0) out vec4 fragColor;

void main() {
    fragColor = vec4(1.0);
}
